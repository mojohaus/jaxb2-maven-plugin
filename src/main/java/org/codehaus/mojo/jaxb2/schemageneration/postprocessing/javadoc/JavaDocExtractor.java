package org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc;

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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;

import com.thoughtworks.qdox.JavaProjectBuilder;
import com.thoughtworks.qdox.model.DocletTag;
import com.thoughtworks.qdox.model.JavaAnnotatedElement;
import com.thoughtworks.qdox.model.JavaAnnotation;
import com.thoughtworks.qdox.model.JavaClass;
import com.thoughtworks.qdox.model.JavaField;
import com.thoughtworks.qdox.model.JavaMethod;
import com.thoughtworks.qdox.model.JavaPackage;
import com.thoughtworks.qdox.model.JavaParameter;
import com.thoughtworks.qdox.model.JavaSource;
import com.thoughtworks.qdox.model.expression.AnnotationValue;
import com.thoughtworks.qdox.model.expression.BinaryOperator;
import com.thoughtworks.qdox.model.expression.FieldRef;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;
import org.apache.maven.plugin.logging.Log;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.ClassLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.FieldLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.MethodLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.PackageLocation;
import org.codehaus.mojo.jaxb2.shared.FileSystemUtilities;
import org.codehaus.mojo.jaxb2.shared.Validate;

/**
 * <p>The schemagen tool operates on compiled bytecode, where JavaDoc comments are not present.
 * However, the javadoc documentation present in java source files is required within the generated
 * XSD to increase usability and produce an XSD which does not loose out on important usage information.</p>
 * <p>The JavaDocExtractor is used as a post processor after creating the XSDs within the compilation
 * unit, and injects XSD annotations into the appropriate XSD elements or types.</p>
 *
 * @author <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>, jGuru Europe AB
 * @since 2.0
 */
public class JavaDocExtractor {

    /**
     * The default value given as the return value from some annotation classes whenever the attribute
     * has not been supplied within the codebase.
     */
    private static final String DEFAULT_VALUE = "##default";

    // Internal state
    private JavaProjectBuilder builder;

    // The encoding of the source files, or null to read sources needing Markdown conversion as UTF-8.
    private Charset charset;
    private Log log;

    /**
     * Creates a JavaDocExtractor wrapping the supplied Maven Log.
     *
     * @param log A non-null Log.
     */
    public JavaDocExtractor(final Log log) {

        // Check sanity
        Validate.notNull(log, "log");

        // Create internal state
        this.log = log;
        this.builder = new JavaProjectBuilder();
    }

    /**
     * Assigns the encoding of the underlying {@link JavaProjectBuilder}.
     *
     * @param encoding The non-empty encoding to be set into the underlying {@link JavaProjectBuilder}.
     */
    public void setEncoding(final String encoding) {
        this.builder.setEncoding(encoding);
        this.charset = Charset.forName(encoding);
    }

    /**
     * Adds the supplied sourceCodeFiles for processing by this JavaDocExtractor.
     *
     * <p>JDK 23+ Markdown documentation comments (lines starting with {@code ///}) are pre-processed
     * into standard {@code /** ... *&#47;} Javadoc format before being passed to QDox, which does not
     * natively support the {@code ///} syntax. This allows {@code createJavaDocAnnotations} to work
     * with both traditional and Markdown-style documentation.</p>
     *
     * @param sourceCodeFiles The non-null List of source code files to add.
     * @return This JavaDocExtractor, for call chaining.
     * @throws IllegalArgumentException If any of the given sourceCodeFiles could not be read properly.
     */
    public JavaDocExtractor addSourceFiles(final List<File> sourceCodeFiles) throws IllegalArgumentException {

        // Check sanity
        Validate.notNull(sourceCodeFiles, "addSourceFiles");

        // Read files in the configured encoding, falling back to UTF-8 when none is set.
        final Charset charset = sourceCharset();

        // Add the files, pre-processing any JDK 23+ Markdown /// documentation comments.
        for (File current : sourceCodeFiles) {
            try {
                final String source = new String(Files.readAllBytes(current.toPath()), charset);

                // Only pay the conversion cost when /// comments are actually present.
                // For files using only traditional /** */ Javadoc, delegate directly to QDox to avoid
                // unnecessary string copying and line-splitting overhead.
                if (source.contains("///")) {
                    builder.addSource(new StringReader(convertMarkdownCommentsToJavadoc(source)));
                } else {
                    builder.addSource(current);
                }
            } catch (IOException e) {
                throw new IllegalArgumentException(
                        "Could not add file [" + FileSystemUtilities.getCanonicalPath(current) + "]", e);
            }
        }

        // All done.
        return this;
    }

    /**
     * Adds the supplied sourceCodeFiles for processing by this JavaDocExtractor.
     *
     * <p>JDK 23+ Markdown documentation comments (lines starting with {@code ///}) are pre-processed
     * into standard {@code /** ... *&#47;} Javadoc format before being passed to QDox, which does not
     * natively support the {@code ///} syntax.</p>
     *
     * @param sourceCodeURLs The non-null List of source code URLs to add.
     * @return This JavaDocExtractor, for call chaining.
     * @throws IllegalArgumentException If any of the given sourceCodeURLs could not be read properly.
     */
    public JavaDocExtractor addSourceURLs(final List<URL> sourceCodeURLs) throws IllegalArgumentException {

        // Check sanity
        Validate.notNull(sourceCodeURLs, "sourceCodeURLs");

        // Add the URLs, pre-processing any JDK 23+ Markdown /// documentation comments.
        for (URL current : sourceCodeURLs) {
            try {
                // Read the source content from the URL in the configured encoding, or UTF-8 when none is set.
                final StringBuilder sb = new StringBuilder();
                try (BufferedReader reader =
                        new BufferedReader(new InputStreamReader(current.openStream(), sourceCharset()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }
                final String source = sb.toString();

                // Only pay the conversion cost when /// comments are actually present.
                if (source.contains("///")) {
                    builder.addSource(new StringReader(convertMarkdownCommentsToJavadoc(source)));
                } else {
                    builder.addSource(current);
                }
            } catch (IOException e) {
                throw new IllegalArgumentException("Could not add URL [" + current.toString() + "]", e);
            }
        }

        // All done
        return this;
    }

    /**
     * Converts JDK 23+ Markdown documentation comments ({@code ///}) to standard Javadoc
     * ({@code /** ... *&#47;}) format so that QDox can parse them.
     *
     * <p>JEP 467 defines Markdown documentation comments as consecutive lines where each line
     * begins with optional whitespace followed by {@code ///}. A group of consecutive {@code ///}
     * lines is treated as a single documentation comment. Blank {@code ///} lines (i.e., just
     * {@code ///} with no following content) produce an empty comment line, analogous to an empty
     * line in traditional Javadoc.</p>
     *
     * <p>Algorithm:</p>
     * <ol>
     *   <li>Scan each line to detect runs of consecutive {@code ///} lines.</li>
     *   <li>Replace the leading {@code ///} on the first line with {@code /**} and strip the {@code ///}
     *       prefix from subsequent lines (replacing it with {@code  *}), then close the block with
     *       {@code  *&#47;} after the last {@code ///} line in the run.</li>
     *   <li>Non-{@code ///} lines pass through unchanged.</li>
     * </ol>
     *
     * @param source The Java source code text to transform. Must not be null.
     * @return The transformed source text with all {@code ///} comment runs replaced by Javadoc blocks.
     */
    static String convertMarkdownCommentsToJavadoc(final String source) {

        // Split preserving original line endings so the reconstructed source compiles cleanly.
        final String[] lines = source.split("\n", -1);
        final List<String> result = new ArrayList<>(lines.length + 16);

        // Accumulate a run of consecutive /// lines; flush to a /** ... */ block when the run ends.
        final List<String> markdownRun = new ArrayList<>();

        for (final String line : lines) {

            // Detect a Markdown documentation comment line: optional whitespace then "///".
            // We use trimmed detection but preserve the leading whitespace for the converted output.
            final String trimmed = line.stripLeading();
            if (trimmed.startsWith("///")) {

                // Record the leading indentation of the first line in this run; all subsequent
                // lines in the run use the same indent to produce well-aligned Javadoc.
                final String indent = line.substring(0, line.length() - trimmed.length());

                // Strip the "///" prefix and the optional single space that follows it
                // (JEP 467 specifies that one leading space is consumed, matching Javadoc's "* " convention).
                final String withPrefixRemoved =
                        trimmed.length() > 3 && trimmed.charAt(3) == ' ' ? trimmed.substring(4) : trimmed.substring(3);

                // Splitting a CRLF source on "\n" leaves a "\r" on each line; keep it out of the comment text.
                final String content = withPrefixRemoved.endsWith("\r")
                        ? withPrefixRemoved.substring(0, withPrefixRemoved.length() - 1)
                        : withPrefixRemoved;

                // Encode the indent and content; defer actual output until the run ends.
                markdownRun.add(indent + content);

            } else {

                // Non-/// line: flush any accumulated Markdown run first.
                if (!markdownRun.isEmpty()) {
                    flushMarkdownRun(markdownRun, result);
                    markdownRun.clear();
                }

                result.add(line);
            }
        }

        // Flush any trailing Markdown run at end of file.
        if (!markdownRun.isEmpty()) {
            flushMarkdownRun(markdownRun, result);
        }

        return String.join("\n", result);
    }

    /**
     * Converts the accumulated run of Markdown {@code ///} comment lines into a {@code /** ... *&#47;}
     * Javadoc block and appends it to {@code output}.
     *
     * <p>Example: a run with entries {@code ["Controls foo.", "", "Defaults to false."]} and
     * indent {@code "    "} becomes:</p>
     * <pre>
     *     /**
     *      * Controls foo.
     *      *
     *      * Defaults to false.
     *      *&#47;
     * </pre>
     *
     * @param run    Non-empty list of {@code "indent + content"} strings from consecutive {@code ///} lines.
     * @param output The target list to append converted Javadoc lines to.
     */
    private static void flushMarkdownRun(final List<String> run, final List<String> output) {

        // Derive indent from the first line: everything before the first non-whitespace character.
        // (All lines in a run share the same indent by construction in convertMarkdownCommentsToJavadoc.)
        final String firstLine = run.get(0);
        final String indent = firstLine.substring(
                0, firstLine.length() - firstLine.stripLeading().length());

        // Opening delimiter.
        output.add(indent + "/**");

        // Body: one " * <content>" line per run entry.
        for (final String entry : run) {
            // Entry is "indent + content"; strip the common indent prefix to get just the content.
            final String content = entry.substring(Math.min(indent.length(), entry.length()));
            output.add(indent + " * " + content);
        }

        // Closing delimiter.
        output.add(indent + " */");
    }

    /**
     * Processes all supplied Java source Files and URLs to extract JavaDocData for all ClassLocations from which
     * JavaDoc has been collected.
     *
     * @return A SearchableDocumentation relating SortableLocations and their paths to harvested JavaDocData.
     */
    public SearchableDocumentation process() {

        // Start processing.
        final SortedMap<SortableLocation, JavaDocData> dataHolder = new TreeMap<>();
        final Collection<JavaSource> sources = builder.getSources();

        if (log.isInfoEnabled()) {
            log.info("Processing [" + sources.size() + "] java sources.");
        }

        for (JavaSource current : sources) {

            // Add the package-level JavaDoc
            final JavaPackage currentPackage = current.getPackage();
            final String packageName = currentPackage.getName();
            addEntry(dataHolder, new PackageLocation(packageName), currentPackage);

            if (log.isDebugEnabled()) {
                log.debug("Added package-level JavaDoc for [" + packageName + "]");
            }

            for (JavaClass currentClass : current.getClasses()) {
                addClassEntries(dataHolder, packageName, currentClass, false);
            }
        }

        // JAXB names the schema type of a nested class after its simple name, so its JavaDoc is keyed like that
        // of a top-level class. Nested classes come after all top-level ones and never replace a location that
        // is already documented, so a nested Line cannot overwrite the JavaDoc of a top-level Line.
        for (JavaSource current : sources) {
            final String packageName = current.getPackage().getName();
            for (JavaClass currentClass : nestedClassesOf(current.getClasses())) {
                addClassEntries(dataHolder, packageName, currentClass, true);
            }
        }

        // All done.
        return new ReadOnlySearchableDocumentation(dataHolder);
    }

    /**
     * Adds the JavaDoc of the supplied class and of its fields and methods to the dataHolder.
     *
     * @param dataHolder   The map receiving the harvested JavaDoc.
     * @param packageName  The name of the package holding the class.
     * @param currentClass The class to harvest JavaDoc from.
     * @param nested       {@code true} for a nested class, which is skipped if its location is already taken.
     */
    private void addClassEntries(
            final SortedMap<SortableLocation, JavaDocData> dataHolder,
            final String packageName,
            final JavaClass currentClass,
            final boolean nested) {

        // Add the class-level JavaDoc
        final String simpleClassName = currentClass.getName();
        final String classXmlName =
                getAnnotationAttributeValueFrom(XmlType.class, "name", currentClass.getAnnotations(), currentClass);

        final ClassLocation classLocation = new ClassLocation(packageName, simpleClassName, classXmlName);
        if (nested && dataHolder.containsKey(classLocation)) {
            if (log.isDebugEnabled()) {
                log.debug("Skipping JavaDoc of nested class [" + currentClass.getFullyQualifiedName()
                        + "], as another class already documents [" + classLocation + "]");
            }
            return;
        }
        addEntry(dataHolder, classLocation, currentClass);

        if (log.isDebugEnabled()) {
            log.debug("Added class-level JavaDoc for [" + classLocation + "]");
        }

        for (JavaField currentField : currentClass.getFields()) {

            final List<JavaAnnotation> currentFieldAnnotations = currentField.getAnnotations();
            String annotatedXmlName = null;

            //
            // Is this field a collection, annotated with @XmlElementWrapper?
            // If so, the documentation should pertain to the corresponding XML Sequence,
            // rather than the individual XML elements.
            //
            if (hasAnnotation(XmlElementWrapper.class, currentFieldAnnotations)) {

                // There are 2 cases here:
                //
                // 1: The XmlElementWrapper is named.
                // ==================================
                // @XmlElementWrapper(name = "foobar")
                // @XmlElement(name = "aString")
                // private List<String> strings;
                //
                // ==> annotatedXmlName == "foobar"
                //
                // 2: The XmlElementWrapper is not named.
                // ======================================
                // @XmlElementWrapper
                // @XmlElement(name = "anInteger")
                // private SortedSet<Integer> integerSet;
                //
                // ==> annotatedXmlName == "integerSet"
                //
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlElementWrapper.class, "name", currentFieldAnnotations, currentClass);

                if (annotatedXmlName == null || annotatedXmlName.equals(DEFAULT_VALUE)) {
                    annotatedXmlName = currentField.getName();
                }
            }

            // Find the XML name if provided within an annotation.
            if (annotatedXmlName == null) {
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlElement.class, "name", currentFieldAnnotations, currentClass);
            }

            if (annotatedXmlName == null) {
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlAttribute.class, "name", currentFieldAnnotations, currentClass);
            }
            if (annotatedXmlName == null) {
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlEnumValue.class, "value", currentFieldAnnotations, currentClass);
            }

            // Add the field-level JavaDoc
            final FieldLocation fieldLocation = new FieldLocation(
                    packageName, simpleClassName, classXmlName, currentField.getName(), annotatedXmlName);

            addEntry(dataHolder, fieldLocation, currentField);

            if (log.isDebugEnabled()) {
                log.debug("Added field-level JavaDoc for [" + fieldLocation + "]");
            }
        }

        for (JavaMethod currentMethod : currentClass.getMethods()) {

            final List<JavaAnnotation> currentMethodAnnotations = currentMethod.getAnnotations();
            String annotatedXmlName = null;

            //
            // Is this field a collection, annotated with @XmlElementWrapper?
            // If so, the documentation should pertain to the corresponding XML Sequence,
            // rather than the individual XML elements.
            //
            if (hasAnnotation(XmlElementWrapper.class, currentMethodAnnotations)) {

                // There are 2 cases here:
                //
                // 1: The XmlElementWrapper is named.
                // ==================================
                // @XmlElementWrapper(name = "foobar")
                // @XmlElement(name = "aString")
                // public List<String> getStrings() { ... };
                //
                // ==> annotatedXmlName == "foobar"
                //
                // 2: The XmlElementWrapper is not named.
                // ======================================
                // @XmlElementWrapper
                // @XmlElement(name = "anInteger")
                // public SortedSet<Integer> getIntegerSet() { ... };
                //
                // ==> annotatedXmlName == "getIntegerSet"
                //
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlElementWrapper.class, "name", currentMethodAnnotations, currentClass);

                if (annotatedXmlName == null || annotatedXmlName.equals(DEFAULT_VALUE)) {
                    annotatedXmlName = currentMethod.getName();
                }
            }

            // Find the XML name if provided within an annotation.
            if (annotatedXmlName == null) {
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlElement.class, "name", currentMethod.getAnnotations(), currentClass);
            }

            if (annotatedXmlName == null) {
                annotatedXmlName = getAnnotationAttributeValueFrom(
                        XmlAttribute.class, "name", currentMethod.getAnnotations(), currentClass);
            }

            // Add the method-level JavaDoc
            final MethodLocation location = new MethodLocation(
                    packageName,
                    simpleClassName,
                    classXmlName,
                    currentMethod.getName(),
                    annotatedXmlName,
                    toParameterTypeNames(currentMethod.getParameters()));
            addEntry(dataHolder, location, currentMethod);

            if (log.isDebugEnabled()) {
                log.debug("Added method-level JavaDoc for [" + location + "]");
            }
        }
    }

    /**
     * Lists the nested classes of the supplied classes at every depth, each class followed by its own nested ones.
     *
     * @param classes The top-level classes of one source file, or the nested classes of one class.
     * @return All classes nested within the supplied ones, in declaration order.
     */
    private static List<JavaClass> nestedClassesOf(final List<JavaClass> classes) {
        final List<JavaClass> toReturn = new ArrayList<>();
        for (JavaClass current : classes) {
            for (JavaClass nested : current.getNestedClasses()) {
                toReturn.add(nested);
                toReturn.addAll(nestedClassesOf(List.of(nested)));
            }
        }
        return toReturn;
    }

    /**
     * Finds the value of the attribute with the supplied name within the first matching JavaAnnotation of
     * the given type encountered in the given annotations List. This is typically used for reading values of
     * annotations such as {@link XmlElement}, {@link XmlAttribute} or {@link XmlEnumValue}.
     *
     * @param annotations    The list of JavaAnnotations to filter from.
     * @param annotationType The type of annotation to read attribute values from.
     * @param attributeName  The name of the attribute the value of which should be returned.
     * @return The first matching JavaAnnotation of type annotationType within the given annotations
     * List, or {@code null} if none was found.
     * @since 2.2
     */
    private String getAnnotationAttributeValueFrom(
            final Class<?> annotationType,
            final String attributeName,
            final List<JavaAnnotation> annotations,
            final JavaClass currentClass) {

        // QDox uses the fully qualified class name of the annotation for comparison.
        // Extract it.
        final String fullyQualifiedClassName = annotationType.getName();

        JavaAnnotation annotation = null;
        String toReturn = null;

        if (annotations != null) {

            for (JavaAnnotation current : annotations) {
                if (current.getType().isA(fullyQualifiedClassName)) {
                    annotation = current;
                    break;
                }
            }

            if (annotation != null) {

                final AnnotationValue propertyValue = annotation.getProperty(attributeName);
                if (propertyValue != null) {
                    toReturn = resolveAnnotationValue(propertyValue, currentClass, this.builder, 0);
                }

                if (toReturn == null) {
                    final Object nameValue = annotation.getNamedParameter(attributeName);

                    if (nameValue instanceof String) {
                        toReturn = ((String) nameValue).trim();

                        // Remove initial and trailing " chars, if present.
                        if (toReturn.startsWith("\"") && toReturn.endsWith("\"") && toReturn.length() >= 2) {
                            toReturn = toReturn.substring(1, toReturn.length() - 1);
                        }
                    }
                }
            }
        }

        // All Done.
        return toReturn;
    }

    /**
     * Finds the innermost of the supplied class and its enclosing classes that declares the given field.
     *
     * @param javaClass The class an annotation value is read in; may be {@code null}.
     * @param fieldName The simple name of the field.
     * @return The declaring class, or {@code null} if neither the class nor any enclosing class declares the field.
     */
    private static JavaClass enclosingClassDeclaring(final JavaClass javaClass, final String fieldName) {
        for (JavaClass current = javaClass; current != null; current = current.getDeclaringClass()) {
            if (current.getFieldByName(fieldName) != null) {
                return current;
            }
        }
        return null;
    }

    private static String resolveAnnotationValue(
            final AnnotationValue val,
            final JavaClass currentClass,
            final JavaProjectBuilder builder,
            final int depth) {

        if (val == null || depth > 5) {
            return null;
        }

        if (val instanceof FieldRef) {
            final FieldRef fr = (FieldRef) val;
            final int partCount = fr.getPartCount();
            if (partCount == 0) {
                return null;
            }

            final String fieldName = fr.getNamePart(partCount - 1);
            JavaClass targetClass = null;

            if (partCount == 1) {
                // As in Java, a simple name is a field of the class itself or of an enclosing class, innermost first.
                targetClass = enclosingClassDeclaring(currentClass, fieldName);
                if (targetClass == null) {
                    targetClass = currentClass;
                }
                if (targetClass != null
                        && targetClass.getFieldByName(fieldName) == null
                        && currentClass.getSource() != null
                        && builder != null) {
                    for (String imp : importedNames(currentClass.getSource())) {
                        if (imp.endsWith("." + fieldName)) {
                            final String className = imp.substring(0, imp.length() - fieldName.length() - 1);
                            final JavaClass c = builder.getClassByName(className);
                            if (c != null && c.getFieldByName(fieldName) != null) {
                                targetClass = c;
                                break;
                            }
                        }
                    }
                    if (targetClass == currentClass && targetClass.getFieldByName(fieldName) == null) {
                        final JavaClass c = staticWildcardImportDeclaring(currentClass.getSource(), fieldName, builder);
                        if (c != null) {
                            targetClass = c;
                        }
                    }
                }
            } else {
                final StringBuilder sb = new StringBuilder();
                for (int i = 0; i < partCount - 1; i++) {
                    if (sb.length() > 0) {
                        sb.append(".");
                    }
                    sb.append(fr.getNamePart(i));
                }
                final String className = sb.toString();

                if (currentClass != null
                        && (className.equals(currentClass.getName())
                                || className.equals(currentClass.getFullyQualifiedName()))) {
                    targetClass = currentClass;
                } else if (currentClass != null) {
                    final JavaClass nested = currentClass.getNestedClassByName(className);
                    if (nested != null && nested.getFieldByName(fieldName) != null) {
                        targetClass = nested;
                    }
                    // A type name may also be an enclosing class, or a class nested in one.
                    for (JavaClass enclosing = currentClass.getDeclaringClass();
                            targetClass == null && enclosing != null;
                            enclosing = enclosing.getDeclaringClass()) {
                        final JavaClass named = className.equals(enclosing.getName())
                                ? enclosing
                                : enclosing.getNestedClassByName(className);
                        if (named != null && named.getFieldByName(fieldName) != null) {
                            targetClass = named;
                        }
                    }
                    if (targetClass == null && currentClass.getSource() != null && builder != null) {
                        for (String imp : importedNames(currentClass.getSource())) {
                            if (imp.equals(className) || imp.endsWith("." + className)) {
                                final JavaClass c = builder.getClassByName(imp);
                                if (c != null && c.getFieldByName(fieldName) != null) {
                                    targetClass = c;
                                    break;
                                }
                            }
                        }
                    }
                    if (targetClass == null && currentClass.getPackage() != null && builder != null) {
                        final String fqcn = currentClass.getPackage().getName() + "." + className;
                        final JavaClass c = builder.getClassByName(fqcn);
                        if (c != null && c.getFieldByName(fieldName) != null) {
                            targetClass = c;
                        }
                    }
                    if (targetClass == null && currentClass.getSource() != null && builder != null) {
                        targetClass =
                                typeWildcardImportDeclaring(currentClass.getSource(), className, fieldName, builder);
                    }
                    if (targetClass == null && builder != null) {
                        final JavaClass c = builder.getClassByName(className);
                        if (c != null && c.getFieldByName(fieldName) != null) {
                            targetClass = c;
                        }
                    }
                }
            }

            if (targetClass != null) {
                final JavaField f = targetClass.getFieldByName(fieldName);
                if (f != null) {
                    final String init = f.getInitializationExpression();
                    if (init != null) {
                        final String parsed = parseStringExpression(init);
                        if (parsed != null) {
                            return parsed;
                        }
                        // Chained constant in the same class
                        final JavaField chained = targetClass.getFieldByName(init.trim());
                        if (chained != null) {
                            final String chainedInit = chained.getInitializationExpression();
                            if (chainedInit != null) {
                                return parseStringExpression(chainedInit);
                            }
                        }
                    }
                }
            }

            return null;
        } else if (val instanceof BinaryOperator) {
            final BinaryOperator bin = (BinaryOperator) val;
            final String left = resolveAnnotationValue(bin.getLeft(), currentClass, builder, depth + 1);
            final String right = resolveAnnotationValue(bin.getRight(), currentClass, builder, depth + 1);
            if (left != null && right != null) {
                return left + right;
            }
            return null;
        } else {
            final Object paramVal = val.getParameterValue();
            if (paramVal != null) {
                final String s = paramVal.toString().trim();
                if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
                    return s.substring(1, s.length() - 1);
                }
                return s;
            }
            return null;
        }
    }

    /**
     * QDox reports a static import as {@code static some.Type.MEMBER}; return the imported names without that
     * keyword, so that statically imported constants resolve like any other import.
     */
    private static List<String> importedNames(final JavaSource source) {
        final List<String> toReturn = new ArrayList<>();
        for (String current : source.getImports()) {
            toReturn.add(
                    current.startsWith("static ")
                            ? current.substring("static ".length()).trim()
                            : current);
        }
        return toReturn;
    }

    /**
     * Find the class that declares {@code fieldName} among the static wildcard imports
     * ({@code import static some.Type.*;}) of {@code source}. As in the Java language, a single static import takes
     * precedence, so callers try those first; and a name that several wildcard-imported classes declare is ambiguous,
     * so this returns {@code null} for it.
     */
    private static JavaClass staticWildcardImportDeclaring(
            final JavaSource source, final String fieldName, final JavaProjectBuilder builder) {
        JavaClass found = null;
        for (String current : source.getImports()) {
            final String imp = current.trim();
            if (!imp.startsWith("static ") || !imp.endsWith(".*")) {
                continue;
            }
            final String className = imp.substring("static ".length(), imp.length() - ".*".length())
                    .trim();
            final JavaClass c = builder.getClassByName(className);
            if (c != null && isStaticallyImportable(c.getFieldByName(fieldName), c, source)) {
                if (found != null && !found.getFullyQualifiedName().equals(c.getFullyQualifiedName())) {
                    return null;
                }
                found = c;
            }
        }
        return found;
    }

    /**
     * Find the class named {@code className} that declares {@code fieldName} among the type wildcard imports
     * ({@code import some.pkg.*;}) of {@code source}. As in the Java language, single-type imports and classes of the
     * same package take precedence, so callers try those first; only a public class can be imported on demand from
     * another package; and a class name that several imported packages declare is ambiguous, so this returns
     * {@code null} for it.
     */
    private static JavaClass typeWildcardImportDeclaring(
            final JavaSource source, final String className, final String fieldName, final JavaProjectBuilder builder) {
        JavaClass found = null;
        for (String current : source.getImports()) {
            final String imp = current.trim();
            if (imp.startsWith("static ") || !imp.endsWith(".*")) {
                continue;
            }
            final String packageName = imp.substring(0, imp.length() - ".*".length());
            final JavaClass c = builder.getClassByName(packageName + "." + className);
            if (c != null && c.isPublic() && c.getFieldByName(fieldName) != null) {
                if (found != null && !found.getFullyQualifiedName().equals(c.getFullyQualifiedName())) {
                    return null;
                }
                found = c;
            }
        }
        return found;
    }

    private static List<Map.Entry<String, String>> toTagEntries(final List<DocletTag> tags) {
        final List<Map.Entry<String, String>> toReturn = new ArrayList<>();
        for (DocletTag current : tags) {
            toReturn.add(new AbstractMap.SimpleEntry<>(current.getName(), current.getValue()));
        }
        return toReturn;
    }

    private static List<String> toParameterTypeNames(final List<JavaParameter> parameters) {
        final List<String> toReturn = new ArrayList<>();
        for (JavaParameter current : parameters) {
            toReturn.add(current.getType().getFullyQualifiedName());
        }
        return toReturn;
    }

    /**
     * Tells whether a static import in {@code source} can see {@code field}: it must be static, and accessible
     * from {@code source}. An import declaration is not code of a subclass, so a protected or package-private field
     * is accessible only from the same package; interface fields are implicitly public and static.
     */
    private static boolean isStaticallyImportable(
            final JavaField field, final JavaClass declaringClass, final JavaSource source) {
        if (field == null) {
            return false;
        }
        if (declaringClass.isInterface()) {
            return true;
        }
        if (!field.isStatic() || field.isPrivate()) {
            return false;
        }
        return field.isPublic()
                || (source.getPackage() != null
                        && declaringClass
                                .getPackageName()
                                .equals(source.getPackage().getName()));
    }

    private Charset sourceCharset() {
        return charset == null ? StandardCharsets.UTF_8 : charset;
    }

    private static String parseStringExpression(String expr) {
        if (expr == null) {
            return null;
        }
        expr = expr.trim();
        if (expr.startsWith("\"")
                && expr.endsWith("\"")
                && expr.length() >= 2
                && expr.indexOf('"', 1) == expr.length() - 1) {
            return expr.substring(1, expr.length() - 1);
        }
        if (expr.contains("+") && expr.contains("\"")) {
            final String[] parts = expr.split("\\+");
            final StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                final String trimmed = part.trim();
                if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
                    sb.append(trimmed.substring(1, trimmed.length() - 1));
                } else {
                    return null;
                }
            }
            return sb.toString();
        }
        if (expr.startsWith("\"") && expr.endsWith("\"") && expr.length() >= 2) {
            return expr.substring(1, expr.length() - 1);
        }
        return null;
    }

    private static boolean hasAnnotation(final Class<?> annotationType, final List<JavaAnnotation> annotations) {

        if (annotations != null && !annotations.isEmpty() && annotationType != null) {

            final String fullAnnotationClassName = annotationType.getName();

            for (JavaAnnotation current : annotations) {
                if (current.getType().isA(fullAnnotationClassName)) {
                    return true;
                }
            }
        }

        return false;
    }

    //
    // Private helpers
    //

    private void addEntry(
            final SortedMap<SortableLocation, JavaDocData> map,
            final SortableLocation key,
            final JavaAnnotatedElement value) {

        // Check sanity
        if (map.containsKey(key)) {

            // Get something to compare with
            final JavaDocData existing = map.get(key);

            // Is this an empty package-level documentation?
            if (key instanceof PackageLocation) {

                final boolean emptyExisting =
                        existing.getComment() == null || existing.getComment().isEmpty();
                final boolean emptyGiven =
                        value.getComment() == null || value.getComment().isEmpty();

                if (emptyGiven) {
                    if (log.isDebugEnabled()) {
                        log.debug("Skipping processing empty Package javadoc from [" + key + "]");
                    }
                    return;
                } else if (emptyExisting && log.isWarnEnabled()) {
                    log.warn("Overwriting empty Package javadoc from [" + key + "]");
                }
            } else {
                final String given = "[" + value.getClass().getName() + "]: " + value.getComment();
                throw new IllegalArgumentException("Not processing duplicate SortableLocation [" + key + "]. "
                        + "\n Existing: " + existing
                        + ".\n Given: [" + given + "]");
            }
        }

        // Validate.isTrue(!map.containsKey(key), "Found duplicate SortableLocation [" + key + "] in map. "
        //         + "Current map keySet: " + map.keySet() + ". Got comment: [" + value.getComment() + "]");

        map.put(key, new JavaDocData(value.getComment(), toTagEntries(value.getTags())));
    }

    /**
     * Standard read-only SearchableDocumentation implementation.
     */
    private class ReadOnlySearchableDocumentation implements SearchableDocumentation {

        // Internal state
        private TreeMap<String, SortableLocation> keyMap;
        private SortedMap<? extends SortableLocation, JavaDocData> valueMap;

        ReadOnlySearchableDocumentation(final SortedMap<SortableLocation, JavaDocData> valueMap) {

            // Create internal state
            this.valueMap = valueMap;

            keyMap = new TreeMap<>();
            for (Map.Entry<SortableLocation, JavaDocData> current : valueMap.entrySet()) {

                final SortableLocation key = current.getKey();
                keyMap.put(key.getPath(), key);
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SortedSet<String> getPaths() {
            return Collections.unmodifiableSortedSet(keyMap.navigableKeySet());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public JavaDocData getJavaDoc(final String path) {

            // Check sanity
            Validate.notNull(path, "path");

            // All done.
            final SortableLocation location = getLocation(path);
            return location == null ? null : valueMap.get(location);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        @SuppressWarnings("unchecked")
        public <T extends SortableLocation> T getLocation(final String path) {

            // Check sanity
            Validate.notNull(path, "path");

            // All done
            return (T) keyMap.get(path);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        @SuppressWarnings("unchecked")
        public SortedMap<SortableLocation, JavaDocData> getAll() {
            return (SortedMap<SortableLocation, JavaDocData>) Collections.unmodifiableSortedMap(valueMap);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        @SuppressWarnings("unchecked")
        public <T extends SortableLocation> SortedMap<T, JavaDocData> getAll(final Class<T> type) {

            // Check sanity
            Validate.notNull(type, "type");

            // Filter the valueMap.
            final SortedMap<T, JavaDocData> toReturn = new TreeMap<>();
            for (Map.Entry<? extends SortableLocation, JavaDocData> current : valueMap.entrySet()) {
                if (type == current.getKey().getClass()) {
                    toReturn.put((T) current.getKey(), current.getValue());
                }
            }

            // All done.
            return toReturn;
        }
    }
}
