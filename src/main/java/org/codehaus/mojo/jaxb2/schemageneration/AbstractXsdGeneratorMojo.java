package org.codehaus.mojo.jaxb2.schemageneration;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

import javax.tools.Diagnostic;
import javax.tools.DiagnosticListener;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.tools.jxc.SchemaGenerator;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import org.codehaus.mojo.jaxb2.AbstractJaxbMojo;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.DefaultJavaDocRenderer;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.JavaDocRenderer;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.JavacJavaDocExtractor;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.SearchableDocumentation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.schemaenhancement.SimpleNamespaceResolver;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.schemaenhancement.TransformSchema;
import org.codehaus.mojo.jaxb2.shared.FileSystemUtilities;
import org.codehaus.mojo.jaxb2.shared.arguments.ArgumentBuilder;
import org.codehaus.mojo.jaxb2.shared.environment.EnvironmentFacet;
import org.codehaus.mojo.jaxb2.shared.environment.ToolExecutionEnvironment;
import org.codehaus.mojo.jaxb2.shared.environment.classloading.ThreadContextClassLoaderBuilder;
import org.codehaus.mojo.jaxb2.shared.environment.locale.LocaleFacet;
import org.codehaus.mojo.jaxb2.shared.environment.logging.LoggingHandlerEnvironmentFacet;
import org.codehaus.mojo.jaxb2.shared.filters.Filter;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.PatternFileFilter;
import org.codehaus.plexus.classworlds.realm.ClassRealm;

/**
 * <p>Abstract superclass for Mojos that generate XSD files from annotated Java Sources.
 * This Mojo delegates execution to the {@code schemagen} tool to perform the XSD file
 * generation. Moreover, the AbstractXsdGeneratorMojo provides an augmented processing
 * pipeline by optionally letting a set of NodeProcessors improve the 'vanilla' XSD files.</p>
 *
 * @author <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>
 * @see <a href="https://eclipse-ee4j.github.io/jaxb-ri/">The JAXB Reference Implementation</a>
 */
public abstract class AbstractXsdGeneratorMojo extends AbstractJaxbMojo {

    /**
     * <p>Pattern matching the names of files emitted by the JAXB/JDK SchemaGenerator.
     * According to the JAXB Schema Generator documentation:</p>
     * <blockquote>There is no way to control the name of the generated schema files at this time.</blockquote>
     */
    public static final Pattern SCHEMAGEN_EMITTED_FILENAME = Pattern.compile("schema\\p{javaDigit}+.xsd");

    /**
     * <p>The default JavaDocRenderer used unless another JavaDocRenderer should be used.</p>
     *
     * @see #javaDocRenderer
     * @since 2.0
     */
    public static final JavaDocRenderer STANDARD_JAVADOC_RENDERER = new DefaultJavaDocRenderer();

    /**
     * Specification for packages which must be loaded using the SystemToolClassLoader (and not in the plugin's
     * ThreadContext ClassLoader). The SystemToolClassLoader is used by SchemaGen to process some stuff from the
     * {@code tools.jar} archive, in particular its exception types used to signal JAXB annotation Exceptions.
     *
     * @see ToolProvider#getSystemToolClassLoader()
     */
    public static final List<String> SYSTEM_TOOLS_CLASSLOADER_PACKAGES =
            Arrays.asList("com.sun.source.util", "com.sun.source.tree");

    // Internal state
    private static final int SCHEMAGEN_INCORRECT_OPTIONS = -1;
    private static final int SCHEMAGEN_JAXB_ERRORS = 1;

    /**
     * <p>A List holding desired schema mappings, each of which binds a schema namespace URI to its desired prefix
     * [optional] and the name of the resulting schema file [optional]. All given elements (uri, prefix, file) must be
     * unique within the configuration; no two elements may have the same values.</p>
     * <p>The example schema configuration below maps two namespace uris to prefixes and generated file names. This implies
     * that <tt>http://some/namespace</tt> will be represented by the prefix <tt>some</tt> within the generated XML
     * Schema files; creating namespace definitions on the form <tt>xmlns:some="http://some/namespace"</tt>, and
     * corresponding uses on the form <tt>&lt;xs:element minOccurs="0"
     * ref="<strong>some:</strong>anOptionalElementInSomeNamespace"/></tt>. Moreover, the file element defines that the
     * <tt>http://some/namespace</tt> definitions will be written to the file <tt>some_schema.xsd</tt>, and that all
     * import references will be on the form <tt>&lt;xs:import namespace="http://some/namespace"
     * schemaLocation="<strong>some_schema.xsd</strong>"/></tt></p>
     * <p>The example configuration below also performs identical operations for the namespace uri
     * <tt>http://another/namespace</tt> with the prefix <tt>another</tt> and the file <tt>another_schema.xsd</tt>.
     * </p>
     * <pre>
     *     <code>
     * &lt;transformSchemas>
     *   &lt;transformSchema>
     *     &lt;uri>http://some/namespace&lt;/uri>
     *     &lt;toPrefix>some&lt;/toPrefix>
     *     &lt;toFile>some_schema.xsd&lt;/toFile>
     *   &lt;transformSchema>
     *     &lt;uri>http://another/namespace&lt;/uri>
     *     &lt;toPrefix>another&lt;/toPrefix>
     *     &lt;toFile>another_schema.xsd&lt;/toFile>
     *   &lt;/transformSchema>
     * &lt;/transformSchemas>
     *     </code>
     * </pre>
     *
     * @since 1.4
     */
    @Parameter
    private List<TransformSchema> transformSchemas;

    /**
     * <strong>Deprecated - will be removed in a future release</strong>
     * <p>From plugin version 2.4, this parameter will not be used.
     * Instead, episode files are generated by default with all JAXB operations.</p>
     * <p>Starting with plugin version 2.4, use the parameter {@link #episodeFileName} to provide a custom
     * name of the generated episode File (or rely on the standard file name {@link #STANDARD_EPISODE_FILENAME}).</p>
     *
     * @since 2.0
     * @deprecated
     */
    @Deprecated
    @Parameter(defaultValue = "true")
    protected boolean generateEpisode;

    /**
     * <p>Corresponding SchemaGen parameter: {@code episode}.</p>
     * <p>Generate an episode file with the supplied name from this XSD generation, so that other schemas that rely
     * on this schema can be compiled later and rely on classes that are generated from this compilation.
     * The generated episode file is simply a JAXB customization file (but with vendor extensions), normally known
     * as a <em>binding file</em> with the suffix <code>.xjb</code>.</p>
     * <p>If the <code>episodeFileName</code> parameter is not given, the episode file name is synthesized on the form
     * <code>"episode_" + executionID + ".xjb"</code> - typically something like <em>episode_schemagen.xjb</em>, but
     * it depends on the actual ID given in the execution element:</p>
     * <pre>
     *     <code>
     * &lt;executions&gt;
     *     &lt;execution&gt;
     *         &lt;id&gt;schemagen&lt;/id&gt;
     *         &lt;goals&gt;
     *             &lt;goal&gt;schemagen&lt;/goal&gt;
     *         &lt;/goals&gt;
     *     &lt;/execution&gt;
     * &lt;/executions&gt;
     *      </code>
     * </pre>
     *
     * @see #STANDARD_EPISODE_FILENAME
     * @since 2.4
     */
    @Parameter
    protected String episodeFileName;

    /**
     * <p>If {@code true}, Elements or Attributes in the generated XSD files will be annotated with any
     * JavaDoc found for their respective properties. If {@code false}, no XML documentation annotations will be
     * generated in post-processing any results from the JAXB SchemaGenerator.</p>
     *
     * @since 2.0
     */
    @Parameter(defaultValue = "true")
    protected boolean createJavaDocAnnotations;

    /**
     * <p>If {@code true}, post-processing qualifies any unprefixed {@code <xs:element ref="..."/>} references
     * with the prefix of the schema's target namespace. This fixes a schemagen bug where element references to
     * elements within the target namespace are emitted without a prefix in schemas that declare no default
     * namespace, causing downstream tools (such as XJC) to reject the schema.</p>
     *
     * @since 4.1.1
     */
    @Parameter(defaultValue = "true", property = "jaxb2.qualifyUnprefixedReferences")
    protected boolean qualifyUnprefixedReferences = true;

    /**
     * <p>A renderer used to create XML annotation text from JavaDoc comments found within the source code.
     * Unless another implementation is provided, the standard JavaDocRenderer used is
     * {@linkplain org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.DefaultJavaDocRenderer}.</p>
     *
     * @see org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.DefaultJavaDocRenderer
     * @since 2.0
     */
    @Parameter
    protected JavaDocRenderer javaDocRenderer;

    /**
     * <p>Removes all files from the output directory before running SchemaGenerator.</p>
     *
     * @since 2.0
     */
    @Parameter(defaultValue = "true")
    protected boolean clearOutputDir;

    /**
     * <p>XSD schema files are not generated from POM projects or if no includes have been supplied.</p>
     * {@inheritDoc}
     */
    @Override
    protected boolean shouldExecutionBeSkipped() {

        boolean toReturn = false;

        if ("pom".equalsIgnoreCase(getProject().getPackaging())) {
            warnAboutIncorrectPluginConfiguration("packaging", "POM-packaged projects should not generate XSDs.");
            toReturn = true;
        }

        if (getSources().isEmpty()) {
            warnAboutIncorrectPluginConfiguration("sources", "At least one Java Source file has to be included.");
            toReturn = true;
        }

        // All done.
        return toReturn;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected boolean isReGenerationRequired() throws MojoExecutionException {

        final File outputDir = getOutputDirectory();
        if (!FileSystemUtilities.containsFiles(outputDir)) {
            if (getLog().isDebugEnabled()) {
                getLog().debug("Output directory [" + FileSystemUtilities.getCanonicalPath(outputDir)
                        + "] does not exist or contains no files. XML Schema (re-)generation required.");
            }
            return true;
        }

        //
        // Use the stale flag method to identify if we should re-generate the XSDs from the sources.
        // Basically, we should re-generate the XSDs if:
        //
        // a) The staleFile does not exist
        // b) The staleFile exists and is older than one of the sources (Java or XJB files).
        //    "Older" is determined by comparing the modification timestamp of the staleFile and the source files.
        //
        final Path staleFile = getStaleFile();
        final String debugPrefix = "StaleFile [" + FileSystemUtilities.getCanonicalPath(staleFile.toFile()) + "]";

        boolean stale = !Files.exists(staleFile);
        if (stale) {
            getLog().debug(debugPrefix + " not found. XML Schema (re-)generation required.");
        } else {

            final List<Path> sources = getSources();

            if (getLog().isDebugEnabled()) {
                getLog().debug(debugPrefix + " found. Checking timestamps on source Java "
                        + "files to determine if XML Schema (re-)generation is required.");
            }

            final long staleFileLastModified = FileSystemUtilities.lastModified(staleFile);
            for (Path current : sources) {

                // An unreadable source cannot be compared with the staleFile.
                // Re-generate to be on the safe side.
                // File.canRead(), unlike Files.isReadable(), ignores Windows ACLs, as this check always has.
                final File currentFile = current.toFile();
                if (!currentFile.exists() || (currentFile.isFile() && !currentFile.canRead())) {

                    if (getLog().isDebugEnabled()) {
                        getLog().debug("Could not read source [" + current + "]");
                    }
                    stale = true;
                    break;
                }

                if (FileSystemUtilities.lastModified(current) > staleFileLastModified) {

                    if (getLog().isDebugEnabled()) {
                        getLog().debug(current + " is newer than the stale flag file.");
                    }
                    stale = true;
                }
            }
        }

        // All done.
        return stale;
    }

    /**
     * Imports the {@link #SYSTEM_TOOLS_CLASSLOADER_PACKAGES} into the given plugin realm.
     * Maven gives all modules of a build that use this plugin the same plugin realm, so schemagen
     * executions in a parallel build call this at the same time. {@link ClassRealm#importFrom(ClassLoader, String)}
     * is not thread-safe, so the imports are made while holding the realm's lock.
     *
     * @param realm the plugin realm that loaded this mojo.
     */
    static void importSystemToolsPackages(final ClassRealm realm) {
        synchronized (realm) {
            for (String current : SYSTEM_TOOLS_CLASSLOADER_PACKAGES) {
                realm.importFrom((ClassLoader) null, current);
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected boolean performExecution() throws MojoExecutionException, MojoFailureException {

        boolean updateStaleFileTimestamp = false;
        ToolExecutionEnvironment environment = null;

        try {

            //
            // Ensure that classes that SchemaGen expects to be loaded in the SystemToolClassLoader
            // is delegated to that ClassLoader, to comply with SchemaGen's internal reflective loading
            // of classes. Otherwise we will have ClassCastExceptions instead of proper execution.
            //
            importSystemToolsPackages((ClassRealm) getClass().getClassLoader());

            // Configure the ThreadContextClassLoaderBuilder, to enable synthesizing a correct ClassPath for the tool.
            final ThreadContextClassLoaderBuilder classLoaderBuilder = ThreadContextClassLoaderBuilder.createFor(
                            this.getClass(), getLog(), getEncoding(false))
                    .addPaths(getClasspath())
                    .addPaths(getProject().getCompileSourceRoots());

            final LocaleFacet localeFacet = locale == null ? null : LocaleFacet.createFor(locale, getLog());

            // Create the execution environment as required by the XJC tool.
            environment = new ToolExecutionEnvironment(
                    getLog(),
                    classLoaderBuilder,
                    LoggingHandlerEnvironmentFacet.create(getLog(), getClass(), getEncoding(false)),
                    localeFacet);
            final String projectBasedirPath =
                    FileSystemUtilities.getCanonicalPath(getProject().getBasedir());

            // Add any extra configured EnvironmentFacets, as configured in the POM.
            if (extraFacets != null) {
                for (EnvironmentFacet current : extraFacets) {
                    environment.add(current);
                }
            }

            // Setup the environment.
            environment.setup();

            // Ensure that the outputDirectory and workDirectory exist and are cleared
            // before compiling arguments so that episode file calculation operates on a clean directory.
            validateOutputDirectory(getOutputDirectory(), clearOutputDir, "outputDirectory");
            validateOutputDirectory(getWorkDirectory(), clearOutputDir, "workDirectory");
            FileSystemUtilities.createDirectory(getOutputDirectory(), clearOutputDir);
            FileSystemUtilities.createDirectory(getWorkDirectory(), clearOutputDir);

            // Compile the SchemaGen arguments
            final File episodeFile = getEpisodeFile(episodeFileName);
            final List<Path> sources = getSources();

            File tempEpisodeFile = null;
            File episodeFileToPass = episodeFile;
            if (generateEpisode && episodeFile.getAbsolutePath().contains(" ")) {
                tempEpisodeFile = createSafeTempEpisodeFile();
                episodeFileToPass = tempEpisodeFile;
            }

            final String[] schemaGenArguments =
                    getSchemaGenArguments(environment.getClassPathAsArgument(), episodeFileToPass, sources);

            try {

                // Fire the SchemaGenerator
                final int result = SchemaGenerator.run(
                        schemaGenArguments, Thread.currentThread().getContextClassLoader());

                if (tempEpisodeFile != null && tempEpisodeFile.exists()) {
                    FileSystemUtilities.createDirectory(episodeFile.getParentFile(), false);
                    Files.copy(
                            tempEpisodeFile.toPath(),
                            episodeFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                    tempEpisodeFile.delete();
                }

                if (SCHEMAGEN_INCORRECT_OPTIONS == result) {
                    printSchemaGenCommandAndThrowException(
                            projectBasedirPath, sources, schemaGenArguments, result, null);
                } else if (SCHEMAGEN_JAXB_ERRORS == result) {

                    // TODO: Collect the error message(s) which was emitted by SchemaGen. How can this be done?
                    throw new MojoExecutionException("JAXB errors arose while SchemaGen compiled sources to XML.");
                }

                // Copy generated XSDs and episode files from the WorkDirectory to the OutputDirectory,
                // but do not copy the intermediary bytecode files generated by schemagen.
                final List<Filter<File>> exclusionFilters =
                        PatternFileFilter.createIncludeFilterList(getLog(), "\\.class");

                final List<Path> toCopy = FileSystemUtilities.resolveRecursively(
                        List.of(getWorkDirectory().toPath()), exclusionFilters, getLog());
                for (Path current : toCopy) {

                    // Get the path to the current file
                    final String currentPath = FileSystemUtilities.getCanonicalPath(
                            current.toFile().getAbsoluteFile());
                    final File target = new File(
                            getOutputDirectory(),
                            FileSystemUtilities.relativize(currentPath, getWorkDirectory(), true));

                    // Copy the file to the same relative structure within the output directory.
                    FileSystemUtilities.createDirectory(target.getParentFile(), false);
                    Files.copy(
                            current,
                            target.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                }

                //
                // The XSD post-processing should be applied in the following order:
                //
                // 1. [XsdAnnotationProcessor]:            Inject JavaDoc annotations for Classes and Enums.
                // 2. [QualifyTargetNamespaceReferencesProcessor]: Qualify unprefixed element references.
                // 3. [ChangeNamespacePrefixProcessor]:    Change namespace prefixes within XSDs.
                // 4. [ChangeFilenameProcessor]:           Change the fileNames of XSDs.
                //

                final boolean performPostProcessing =
                        createJavaDocAnnotations || qualifyUnprefixedReferences || transformSchemas != null;
                if (performPostProcessing) {

                    // Map the XML Namespaces to their respective XML URIs (and reverse)
                    // The keys are the generated 'vanilla' XSD file names.
                    final Map<String, SimpleNamespaceResolver> resolverMap =
                            XsdGeneratorHelper.getFileNameToResolverMap(getOutputDirectory());

                    if (createJavaDocAnnotations) {

                        if (getLog().isInfoEnabled()) {
                            getLog().info("XSD post-processing: Adding JavaDoc annotations in generated XSDs.");
                        }

                        // Resolve the sources
                        final List<Path> fileSources = new ArrayList<>();
                        for (Path current : sources) {
                            if (Files.exists(current)) {
                                fileSources.add(current);
                            } else if (getLog().isWarnEnabled()) {
                                getLog().warn("Ignoring nonexistent source file [" + current + "].");
                            }
                        }

                        // The JavaDoc extractor takes Files.
                        final List<File> files = new ArrayList<>();
                        for (Path current : FileSystemUtilities.resolveRecursively(fileSources, null, getLog())) {
                            files.add(current.toFile());
                        }

                        // Acquire JavaDocs
                        final List<File> classpathElements = new ArrayList<>();
                        for (String current : getClasspath()) {
                            classpathElements.add(new File(current));
                        }
                        final JavacJavaDocExtractor extractor = new JavacJavaDocExtractor(getLog());
                        extractor.setEncoding(getEncoding(false));
                        extractor.setClasspath(classpathElements);
                        extractor.addSourceFiles(files);
                        final SearchableDocumentation javaDocs = extractor.process();

                        // Modify the 'vanilla' generated XSDs by inserting the JavaDoc as annotations
                        final JavaDocRenderer renderer =
                                javaDocRenderer == null ? STANDARD_JAVADOC_RENDERER : javaDocRenderer;
                        final int numProcessedFiles = XsdGeneratorHelper.insertJavaDocAsAnnotations(
                                getLog(), getEncoding(false), getOutputDirectory(), javaDocs, renderer);

                        if (getLog().isDebugEnabled()) {
                            getLog().info("XSD post-processing: " + numProcessedFiles + " files processed.");
                        }
                    }

                    if (qualifyUnprefixedReferences) {
                        XsdGeneratorHelper.qualifyUnprefixedElementReferences(
                                resolverMap, getLog(), getOutputDirectory(), getEncoding(false));
                    }

                    if (transformSchemas != null) {

                        if (getLog().isInfoEnabled()) {
                            getLog().info("XSD post-processing: Renaming and converting XSDs.");
                        }

                        // Transform all namespace prefixes as requested.
                        XsdGeneratorHelper.replaceNamespacePrefixes(
                                resolverMap, transformSchemas, getLog(), getOutputDirectory(), getEncoding(false));

                        // Rename all generated schema files as requested.
                        XsdGeneratorHelper.renameGeneratedSchemaFiles(
                                resolverMap, transformSchemas, getLog(), getOutputDirectory(), getEncoding(false));
                    }
                }

            } catch (MojoExecutionException e) {
                throw e;
            } catch (Exception e) {

                // Find the root exception, and print its stack trace to the Maven Log.
                // These invocation target exceptions tend to produce really deep stack traces,
                // hiding the actual root cause of the exception.
                Throwable current = e;
                while (current.getCause() != null) {
                    current = current.getCause();
                }

                getLog().error("Execution failed.");

                //
                // Print a stack trace
                //
                StringBuilder rootCauseBuilder = new StringBuilder();
                rootCauseBuilder.append("\n");
                rootCauseBuilder
                        .append("[Exception]: ")
                        .append(current.getClass().getName())
                        .append("\n");
                rootCauseBuilder
                        .append("[Message]: ")
                        .append(current.getMessage())
                        .append("\n");
                for (StackTraceElement el : current.getStackTrace()) {
                    rootCauseBuilder.append("         ").append(el.toString()).append("\n");
                }
                getLog().error(rootCauseBuilder.toString().replaceAll("[\r\n]+", "\n"));

                printSchemaGenCommandAndThrowException(projectBasedirPath, sources, schemaGenArguments, -1, current);
            }

            // Indicate that the output directory was updated.
            getBuildContext().refresh(getOutputDirectory());

            // Update the modification timestamp of the staleFile.
            updateStaleFileTimestamp = true;

        } finally {

            // Restore the environment
            if (environment != null) {
                environment.restore();
            }
        }

        // Add generated directories to

        // All done.
        return updateStaleFileTimestamp;
    }

    /**
     * @return The working directory to which the SchemaGenerator should initially copy all its generated files,
     * including bytecode files, compiled from java sources.
     */
    protected abstract File getWorkDirectory();

    /**
     * Override this method to acquire a List holding all SchemaGen Java source files for which this
     * AbstractXsdGeneratorMojo should generate Xml Schema Descriptor files.
     *
     * @return A non-null List holding the source files for the XSD generation.
     */
    @Override
    protected abstract List<Path> getSources();

    //
    // Private helpers
    //

    private String[] getSchemaGenArguments(final String classPath, final File episodeFile, final List<Path> sources)
            throws MojoExecutionException {

        final ArgumentBuilder builder = new ArgumentBuilder();

        // Add all flags on the form '-flagName'
        // builder.withFlag();

        // Add all arguments on the form '-argumentName argumentValue'
        // (i.e. in 2 separate elements of the returned String[])
        builder.withNamedArgument("encoding", getEncoding(true));
        builder.withNamedArgument("d", getWorkDirectory().getAbsolutePath());
        builder.withNamedArgument("classpath", classPath);

        if (generateEpisode && episodeFile != null) {
            builder.withNamedArgument("episode", FileSystemUtilities.getCanonicalPath(episodeFile));
        }

        try {

            //
            // The SchemaGenerator does not support directories as arguments:
            // "Caused by: java.lang.IllegalArgumentException: directories not supported"
            // ... implying we must resolve source files in the compilation unit.
            //
            // There seems to be two ways of adding sources to the SchemaGen tool:
            // 1) Using java source files
            //    Define the relative paths to source files, calculated from the System.property "user.dir"
            //    (i.e. *not* the Maven "basedir" property) on the form
            // 'src/main/java/se/west/something/SomeClass.java'.
            //    Sample: javac -d . ../github_jaxb2_plugin/src/it/schemagen-main/src/main/java/se/west/gnat/Foo.java
            //
            // 2) Using bytecode files
            //    Define the CLASSPATH to point to build output directories (such as target/classes), and then use
            //    package notation arguments on the form 'se.west.something.SomeClass'.
            //    Sample: schemagen -d . -classpath brat se.west.gnat.Foo
            //
            // The jaxb2-maven-plugin uses these two methods in the order given.
            //
            builder.withPreCompiledArguments(getSchemaGeneratorSourceFiles(sources));
        } catch (IOException e) {
            throw new MojoExecutionException("Could not compile source paths for the SchemaGenerator", e);
        }

        // All done.
        return logAndReturnToolArguments(builder.build(), "SchemaGen");
    }

    /**
     * <p>The SchemaGenerator does not support directories as arguments, implying we must resolve source
     * files in the compilation unit. This fact is shown when supplying a directory argument as source, when
     * the tool emits:
     * <blockquote>Caused by: java.lang.IllegalArgumentException: directories not supported</blockquote></p>
     * <p>There seems to be two ways of adding sources to the SchemaGen tool:</p>
     * <dl>
     * <dt>1. <strong>Java Source</strong> files</dt>
     * <dd>Define the relative paths to source files, calculated from the System.property {@code user.dir}
     * (i.e. <strong>not</strong> the Maven {@code basedir} property) on the form
     * {@code src/main/java/se/west/something/SomeClass.java}.<br/>
     * <em>Sample</em>: {@code javac -d . .
     * ./github_jaxb2_plugin/src/it/schemagen-main/src/main/java/se/west/gnat/Foo.java}</dd>
     * <dt>2. <strong>Bytecode</strong> files</dt>
     * <dd>Define the {@code CLASSPATH} to point to build output directories (such as target/classes), and then
     * use package notation arguments on the form {@code se.west.something.SomeClass}.<br/>
     * <em>Sample</em>: {@code schemagen -d . -classpath brat se.west.gnat.Foo}</dd>
     * </dl>
     * <p>The jaxb2-maven-plugin uses these two methods in the order given</p>
     *
     * @param sources The compiled sources (as calculated from the local project's
     *                source paths, {@code getSources()}).
     * @return A sorted List holding all sources to be used by the SchemaGenerator. According to the SchemaGenerator
     * documentation, the order in which the source arguments are provided is irrelevant.
     * The sources are to be rendered as the final (open-ended) argument to the schemagen execution.
     * @see #getSources()
     */
    private List<String> getSchemaGeneratorSourceFiles(final List<Path> sources)
            throws IOException, MojoExecutionException {

        final SortedMap<String, String> className2SourcePath = new TreeMap<>();
        final File baseDir = getProject().getBasedir();
        final File userDir = new File(System.getProperty("user.dir"));
        final String encoding = getEncoding(true);

        // 1) Find/add all sources available in the compilation unit.
        for (Path sourcePath : sources) {

            final File sourceCodeFile = sourcePath.toFile();

            // Calculate the relative path for the current source
            final String relativePath =
                    FileSystemUtilities.relativize(FileSystemUtilities.getCanonicalPath(sourceCodeFile), userDir, true);

            if (getLog().isDebugEnabled()) {
                getLog().debug("SourceCodeFile ["
                        + FileSystemUtilities.getCanonicalPath(sourceCodeFile)
                        + "] and userDir [" + FileSystemUtilities.getCanonicalPath(userDir)
                        + "] ==> relativePath: "
                        + relativePath
                        + ". (baseDir: " + FileSystemUtilities.getCanonicalPath(baseDir) + "]");
            }

            //
            // Ensure that we include package-info.java classes in the SchemaGen compilation.
            //
            if (sourceCodeFile.getName().trim().equalsIgnoreCase(PACKAGE_INFO_FILENAME)) {

                final String packageName = readPackageName(sourcePath, encoding);
                if (packageName == null) {
                    throw new MojoExecutionException(
                            "Exactly one package should be present in file [" + sourceCodeFile.getPath() + "]");
                }

                // Make the key indicate that this is the package-info.java file.
                className2SourcePath.put("package-info for (" + packageName + ")", relativePath);
                continue;
            }

            // Map any found FQCN to the relativized path of its source file.
            for (String className : readTopLevelTypeNames(sourcePath, encoding)) {
                if (className2SourcePath.containsKey(className)) {
                    if (getLog().isWarnEnabled()) {
                        getLog().warn("Already mapped. Source class [" + className + "] within ["
                                + className2SourcePath.get(className)
                                + "]. Not overwriting with [" + relativePath + "]");
                    }
                } else {
                    className2SourcePath.put(className, relativePath);
                }
            }
        }

        if (getLog().isDebugEnabled()) {

            final int size = className2SourcePath.size();
            getLog().debug("[ClassName-2-SourcePath Map (size: " + size + ")] ...");

            int i = 0;
            for (Map.Entry<String, String> current : className2SourcePath.entrySet()) {
                getLog().debug("  " + (++i) + "/" + size + ": [" + current.getKey() + "]: " + current.getValue());
            }
            getLog().debug("... End [ClassName-2-SourcePath Map]");
        }

        // Sort the source paths and place them first in the argument array
        final ArrayList<String> toReturn = new ArrayList<>(className2SourcePath.values());
        toReturn.sort(Comparator.naturalOrder());

        // All Done.
        return toReturn;
    }

    /**
     * Parses the given Java source file with the JDK compiler (syntax only; nothing is resolved or compiled).
     *
     * @param source   The Java source file.
     * @param encoding The source encoding passed to the compiler as {@code -encoding}.
     * @return The parsed compilation unit.
     * @throws IOException if the file cannot be read or is not syntactically valid Java.
     */
    private static CompilationUnitTree parse(final Path source, final String encoding) throws IOException {

        final JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IOException("No system Java compiler available; run Maven with a JDK, not a JRE.");
        }

        final List<Diagnostic<? extends JavaFileObject>> errors = new ArrayList<>();
        final DiagnosticListener<JavaFileObject> listener = diagnostic -> {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                errors.add(diagnostic);
            }
        };

        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(listener, null, null)) {
            // Use the platform encoding when none is given.
            final List<String> options =
                    encoding == null ? Arrays.asList("-proc:none") : Arrays.asList("-encoding", encoding, "-proc:none");
            final JavacTask task = (JavacTask) compiler.getTask(
                    null, fileManager, listener, options, null, fileManager.getJavaFileObjects(source));

            CompilationUnitTree result = null;
            for (CompilationUnitTree unit : task.parse()) {
                result = unit;
            }
            if (!errors.isEmpty() || result == null) {
                throw new IOException("Could not parse [" + source + "]"
                        + (errors.isEmpty() ? "" : ": " + errors.get(0).getMessage(null)));
            }
            return result;
        }
    }

    /**
     * Reads the package name declared by the given source file.
     *
     * @param source   The Java source file, normally a {@code package-info.java}.
     * @param encoding The source encoding.
     * @return The package name, or {@code null} if the file declares no package.
     * @throws IOException if the file cannot be read or parsed.
     */
    static String readPackageName(final Path source, final String encoding) throws IOException {
        final ExpressionTree packageName = parse(source, encoding).getPackageName();
        return packageName == null ? null : packageName.toString();
    }

    /**
     * Reads the fully qualified names of the top-level types declared by the given source file.
     *
     * @param source   The Java source file.
     * @param encoding The source encoding.
     * @return The fully qualified names, in declaration order. Nested types are not included.
     * @throws IOException if the file cannot be read or parsed.
     */
    static List<String> readTopLevelTypeNames(final Path source, final String encoding) throws IOException {
        final CompilationUnitTree unit = parse(source, encoding);
        final String prefix = unit.getPackageName() == null ? "" : unit.getPackageName() + ".";

        final List<String> names = new ArrayList<>();
        for (Tree declaration : unit.getTypeDecls()) {
            if (declaration instanceof ClassTree) {
                names.add(prefix + ((ClassTree) declaration).getSimpleName());
            }
        }
        return names;
    }

    private void printSchemaGenCommandAndThrowException(
            final String projectBasedirPath,
            final List<Path> sources,
            final String[] schemaGenArguments,
            final int result,
            final Throwable cause)
            throws MojoExecutionException {

        final StringBuilder errorMsgBuilder = new StringBuilder();
        errorMsgBuilder
                .append("\n+=================== [SchemaGenerator Error '")
                .append(result == -1 ? "<unknown>" : result)
                .append("']\n");
        errorMsgBuilder.append("|\n");
        errorMsgBuilder.append("| SchemaGen did not complete its operation correctly.\n");
        errorMsgBuilder.append("|\n");
        errorMsgBuilder.append("| To re-create the error (and get a proper error message), cd to:\n");
        errorMsgBuilder.append("| ").append(projectBasedirPath).append("\n");
        errorMsgBuilder.append("| ... and fire the following on a command line/in a shell:\n");
        errorMsgBuilder.append("|\n");

        final StringBuilder builder = new StringBuilder("schemagen ");
        for (String current : schemaGenArguments) {
            builder.append(current).append(" ");
        }

        errorMsgBuilder.append("| ").append(builder.toString()).append("\n");
        errorMsgBuilder.append("|\n");
        errorMsgBuilder.append("| The following source files should be processed by schemagen:\n");

        for (int i = 0; i < sources.size(); i++) {
            errorMsgBuilder
                    .append("| ")
                    .append(i)
                    .append(": ")
                    .append(sources.get(i).toString())
                    .append("\n");
        }

        errorMsgBuilder.append("|\n");
        errorMsgBuilder.append("+=================== [End SchemaGenerator Error]\n");

        final String msg = errorMsgBuilder.toString().replaceAll("[\r\n]+", "\n");
        if (cause != null) {
            throw new MojoExecutionException(msg, cause);
        } else {
            throw new MojoExecutionException(msg);
        }
    }

    private File createSafeTempEpisodeFile() throws MojoExecutionException {
        try {
            final File tempFile = File.createTempFile("episode_", ".xjb");
            if (!tempFile.getAbsolutePath().contains(" ")) {
                tempFile.deleteOnExit();
                return tempFile;
            }
            // If default temp directory contains spaces (e.g. username on Windows),
            // attempt to use system temp directories without spaces
            for (String fallbackPath : Arrays.asList(
                    System.getenv("SystemDrive") != null
                            ? System.getenv("SystemDrive") + File.separator + "Temp"
                            : null,
                    File.separator + "tmp",
                    System.getProperty("user.home"))) {
                if (fallbackPath != null) {
                    final File fallbackDir = new File(fallbackPath);
                    if (!fallbackDir.getAbsolutePath().contains(" ")
                            && (fallbackDir.isDirectory() || fallbackDir.mkdirs())) {
                        final File fallbackFile = File.createTempFile("episode_", ".xjb", fallbackDir);
                        if (!fallbackFile.getAbsolutePath().contains(" ")) {
                            fallbackFile.deleteOnExit();
                            tempFile.delete();
                            return fallbackFile;
                        }
                        fallbackFile.delete();
                    }
                }
            }
            return tempFile;
        } catch (IOException e) {
            throw new MojoExecutionException("Could not create temporary episode file", e);
        }
    }
}
