package org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc;

/*
 * Copyright MojoHaus and Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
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

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticListener;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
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
 * <p>Extracts the JavaDoc of classes, fields, methods and packages from Java sources, which it reads with the JDK
 * compiler API.</p>
 * <p>The sources are parsed and analyzed, but not compiled, by the system Java compiler. The XML names in
 * annotations are taken from the annotation values javac has resolved, so constants are folded by the compiler,
 * whatever way they are declared. The compiler needs the classpath of the sources, to resolve the JAXB annotations
 * and the types used as method parameters.</p>
 *
 * @since 2.3
 */
public class JavacJavaDocExtractor {

    /**
     * The default value given as the return value from some annotation classes whenever the attribute
     * has not been supplied within the codebase.
     */
    private static final String DEFAULT_VALUE = "##default";

    /**
     * The value javac reports for an annotation value it could not resolve.
     */
    private static final String ERROR_VALUE = "<error>";

    // Internal state
    private final Log log;
    private final List<JavaFileObject> sources = new ArrayList<>();
    private final List<File> classpath = new ArrayList<>();

    // The encoding of the source files, or null when none is set: sources are then read as UTF-8, and javac
    // is given no -encoding option.
    private Charset charset;
    private String encoding;

    /**
     * Creates a JavacJavaDocExtractor wrapping the supplied Maven Log.
     *
     * @param log A non-null Log.
     */
    public JavacJavaDocExtractor(final Log log) {

        // Check sanity
        Validate.notNull(log, "log");

        // Create internal state
        this.log = log;
    }

    /**
     * Assigns the encoding the source files are read in.
     *
     * @param encoding The non-empty encoding of the source files.
     */
    public void setEncoding(final String encoding) {
        this.charset = Charset.forName(encoding);
        this.encoding = encoding;
    }

    /**
     * Assigns the classpath the compiler resolves the types of the sources from.
     *
     * @param classpathElements The directories and jar files making up the classpath, never {@code null}.
     */
    public void setClasspath(final List<File> classpathElements) {

        // Check sanity
        Validate.notNull(classpathElements, "classpathElements");

        this.classpath.clear();
        this.classpath.addAll(classpathElements);
    }

    /**
     * Adds the supplied sourceCodeFiles for processing by this JavacJavaDocExtractor.
     *
     * <p>JDK 23+ Markdown documentation comments (lines starting with {@code ///}) are converted into standard
     * {@code /** ... *&#47;} Javadoc before the compiler reads them, so the result does not depend on the JDK
     * running the build.</p>
     *
     * @param sourceCodeFiles The non-null List of source code files to add.
     * @return This JavacJavaDocExtractor, for call chaining.
     * @throws IllegalArgumentException If any of the given sourceCodeFiles could not be read properly.
     */
    public JavacJavaDocExtractor addSourceFiles(final List<File> sourceCodeFiles) throws IllegalArgumentException {

        // Check sanity
        Validate.notNull(sourceCodeFiles, "addSourceFiles");

        for (File current : sourceCodeFiles) {
            try {
                final String source = new String(Files.readAllBytes(current.toPath()), sourceCharset());
                sources.add(new InMemorySource(current.toURI(), source));
            } catch (IOException e) {
                throw new IllegalArgumentException(
                        "Could not add file [" + FileSystemUtilities.getCanonicalPath(current) + "]", e);
            }
        }

        // All done.
        return this;
    }

    /**
     * Adds the supplied sourceCodeURLs for processing by this JavacJavaDocExtractor.
     *
     * @param sourceCodeURLs The non-null List of source code URLs to add.
     * @return This JavacJavaDocExtractor, for call chaining.
     * @throws IllegalArgumentException If any of the given sourceCodeURLs could not be read properly.
     */
    public JavacJavaDocExtractor addSourceURLs(final List<URL> sourceCodeURLs) throws IllegalArgumentException {

        // Check sanity
        Validate.notNull(sourceCodeURLs, "sourceCodeURLs");

        for (URL current : sourceCodeURLs) {
            try {
                final byte[] bytes;
                try (InputStream in = current.openStream()) {
                    bytes = in.readAllBytes();
                }
                final String source = new String(bytes, sourceCharset());
                sources.add(new InMemorySource(current.toURI(), source));
            } catch (IOException | URISyntaxException e) {
                throw new IllegalArgumentException("Could not add URL [" + current.toString() + "]", e);
            }
        }

        // All done
        return this;
    }

    /**
     * Processes all supplied Java source Files and URLs to extract JavaDocData for all ClassLocations from which
     * JavaDoc has been collected.
     *
     * @return A SearchableDocumentation relating SortableLocations and their paths to harvested JavaDocData.
     * @throws IllegalStateException If no Java compiler is available to the running JVM, or the sources cannot be read.
     */
    public SearchableDocumentation process() {

        final SortedMap<SortableLocation, JavaDocData> dataHolder = new TreeMap<>();
        if (sources.isEmpty()) {
            return new ReadOnlySearchableDocumentation(dataHolder);
        }

        final JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("No Java compiler is available: run the build on a JDK, not a JRE.");
        }

        final List<Diagnostic<? extends JavaFileObject>> errors = new ArrayList<>();
        final DiagnosticListener<JavaFileObject> listener = diagnostic -> {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                errors.add(diagnostic);
                if (log.isDebugEnabled()) {
                    log.debug("Source analysis: " + diagnostic.getMessage(null));
                }
            }
        };

        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(listener, null, charset)) {

            final List<String> options = new ArrayList<>();
            options.add("-proc:none");
            if (encoding != null) {
                options.add("-encoding");
                options.add(encoding);
            }
            if (!classpath.isEmpty()) {
                options.add("-classpath");
                options.add(classpath.stream().map(File::getPath).collect(Collectors.joining(File.pathSeparator)));
            }

            final JavacTask task = (JavacTask) compiler.getTask(null, fileManager, listener, options, null, sources);
            final List<CompilationUnitTree> units = new ArrayList<>();
            for (CompilationUnitTree current : task.parse()) {
                units.add(current);
            }
            task.analyze();

            if (log.isInfoEnabled()) {
                log.info("Processing [" + units.size() + "] java sources.");
            }

            final DocTrees trees = DocTrees.instance(task);
            final Harvester harvester = new Harvester(trees, errors);

            for (CompilationUnitTree unit : units) {

                // Add the package-level JavaDoc
                final String packageName = packageNameOf(unit);
                final Doc packageDoc = unit.getPackage() == null
                        ? Doc.EMPTY
                        : harvester.docOf(new TreePath(new TreePath(unit), unit.getPackage()));
                addEntry(dataHolder, new PackageLocation(packageName), packageDoc);

                if (log.isDebugEnabled()) {
                    log.debug("Added package-level JavaDoc for [" + packageName + "]");
                }

                for (Tree member : unit.getTypeDecls()) {
                    if (member instanceof ClassTree) {
                        addClassEntries(
                                dataHolder,
                                harvester,
                                packageName,
                                new TreePath(new TreePath(unit), member),
                                null,
                                false);
                    }
                }
            }

            // JAXB names the schema type of a nested class after its simple name, so its JavaDoc is keyed like that
            // of a top-level class. Nested classes come after all top-level ones and never replace a location that
            // is already documented, so a nested Line cannot overwrite the JavaDoc of a top-level Line.
            for (CompilationUnitTree unit : units) {
                final String packageName = packageNameOf(unit);
                for (Tree member : unit.getTypeDecls()) {
                    if (member instanceof ClassTree) {
                        addNestedClassEntries(
                                dataHolder, harvester, packageName, new TreePath(new TreePath(unit), member));
                    }
                }
            }

            // Sources javac cannot read still yield what could be read; tell the user what went wrong.
            if (!errors.isEmpty() && log.isWarnEnabled()) {
                final Diagnostic<? extends JavaFileObject> first = errors.get(0);
                log.warn("Analyzing the java sources reported [" + errors.size() + "] errors; the first is ["
                        + (first.getSource() == null ? "" : first.getSource().getName() + ":")
                        + first.getLineNumber() + ": " + first.getMessage(null)
                        + "]. JavaDoc may be missing for the affected elements.");
            }

        } catch (IOException e) {
            throw new IllegalStateException("Could not analyze the Java sources", e);
        }

        // All done.
        return new ReadOnlySearchableDocumentation(dataHolder);
    }

    /**
     * Finds the XML name a field or method is given by its annotations.
     *
     * <p>A member annotated with {@code @XmlElementWrapper} documents the wrapping XML sequence, rather than the
     * individual elements, so the name of the wrapper wins, defaulting to the name of the member.</p>
     *
     * @param enumValue Whether {@code @XmlEnumValue} counts, which it does for fields only.
     */
    private static String xmlNameOf(
            final Harvester harvester,
            final List<? extends AnnotationTree> annotations,
            final TreePath path,
            final CompilationUnitTree unit,
            final String memberName,
            final boolean enumValue) {

        String name = null;
        if (harvester.hasAnnotation(XmlElementWrapper.class, annotations, path, unit)) {
            name = harvester.annotationValue(XmlElementWrapper.class, "name", annotations, path, unit);
            if (name == null || name.equals(DEFAULT_VALUE)) {
                name = memberName;
            }
        }
        if (name == null) {
            name = harvester.annotationValue(XmlElement.class, "name", annotations, path, unit);
        }
        if (name == null) {
            name = harvester.annotationValue(XmlAttribute.class, "name", annotations, path, unit);
        }
        if (name == null && enumValue) {
            name = harvester.annotationValue(XmlEnumValue.class, "value", annotations, path, unit);
        }
        return name;
    }

    private static String packageNameOf(final CompilationUnitTree unit) {
        return unit.getPackageName() == null ? "" : unit.getPackageName().toString();
    }

    private void addNestedClassEntries(
            final SortedMap<SortableLocation, JavaDocData> dataHolder,
            final Harvester harvester,
            final String packageName,
            final TreePath classPath) {

        for (Tree member : ((ClassTree) classPath.getLeaf()).getMembers()) {
            if (member instanceof ClassTree) {
                final TreePath nestedPath = new TreePath(classPath, member);
                addClassEntries(dataHolder, harvester, packageName, nestedPath, classPath, true);
                addNestedClassEntries(dataHolder, harvester, packageName, nestedPath);
            }
        }
    }

    /**
     * Adds the JavaDoc of the supplied class and of its fields and methods to the dataHolder.
     */
    private void addClassEntries(
            final SortedMap<SortableLocation, JavaDocData> dataHolder,
            final Harvester harvester,
            final String packageName,
            final TreePath classPath,
            final TreePath enclosingPath,
            final boolean nested) {

        final ClassTree classTree = (ClassTree) classPath.getLeaf();
        final CompilationUnitTree unit = classPath.getCompilationUnit();

        // Add the class-level JavaDoc
        final String simpleClassName = classTree.getSimpleName().toString();
        final String classXmlName = harvester.annotationValue(
                XmlType.class, "name", classTree.getModifiers().getAnnotations(), classPath, unit);

        final ClassLocation classLocation = new ClassLocation(packageName, simpleClassName, classXmlName);
        if (nested && dataHolder.containsKey(classLocation)) {
            if (log.isDebugEnabled()) {
                log.debug("Skipping JavaDoc of nested class [" + qualifiedName(packageName, classPath)
                        + "], as another class already documents [" + classLocation + "]");
            }
            return;
        }
        addEntry(dataHolder, classLocation, harvester.docOf(classPath));

        if (log.isDebugEnabled()) {
            log.debug("Added class-level JavaDoc for [" + classLocation + "]");
        }

        for (Tree member : classTree.getMembers()) {

            if (member instanceof VariableTree) {

                final VariableTree field = (VariableTree) member;
                final TreePath fieldPath = new TreePath(classPath, field);
                final List<? extends AnnotationTree> annotations =
                        field.getModifiers().getAnnotations();
                final String fieldName = field.getName().toString();
                final String annotatedXmlName = xmlNameOf(harvester, annotations, fieldPath, unit, fieldName, true);

                // Add the field-level JavaDoc
                final FieldLocation fieldLocation =
                        new FieldLocation(packageName, simpleClassName, classXmlName, fieldName, annotatedXmlName);
                addEntry(dataHolder, fieldLocation, harvester.docOf(fieldPath));

                if (log.isDebugEnabled()) {
                    log.debug("Added field-level JavaDoc for [" + fieldLocation + "]");
                }

            } else if (member instanceof MethodTree && !"<init>".contentEquals(((MethodTree) member).getName())) {

                final MethodTree method = (MethodTree) member;
                final TreePath methodPath = new TreePath(classPath, method);
                final List<? extends AnnotationTree> annotations =
                        method.getModifiers().getAnnotations();
                final String methodName = method.getName().toString();
                final String annotatedXmlName = xmlNameOf(harvester, annotations, methodPath, unit, methodName, false);

                // Add the method-level JavaDoc
                final MethodLocation location = new MethodLocation(
                        packageName,
                        simpleClassName,
                        classXmlName,
                        methodName,
                        annotatedXmlName,
                        harvester.parameterTypeNames(methodPath));
                addEntry(dataHolder, location, harvester.docOf(methodPath));

                if (log.isDebugEnabled()) {
                    log.debug("Added method-level JavaDoc for [" + location + "]");
                }
            }
        }
    }

    private static String qualifiedName(final String packageName, final TreePath classPath) {
        final List<String> names = new ArrayList<>();
        for (TreePath current = classPath; current != null; current = current.getParentPath()) {
            if (current.getLeaf() instanceof ClassTree) {
                names.add(0, ((ClassTree) current.getLeaf()).getSimpleName().toString());
            }
        }
        final String name = String.join(".", names);
        return packageName.isEmpty() ? name : packageName + "." + name;
    }

    private Charset sourceCharset() {
        return charset == null ? StandardCharsets.UTF_8 : charset;
    }

    private void addEntry(
            final SortedMap<SortableLocation, JavaDocData> map, final SortableLocation key, final Doc value) {

        // Check sanity
        if (map.containsKey(key)) {

            // Get something to compare with
            final JavaDocData existing = map.get(key);

            // Is this an empty package-level documentation?
            if (key instanceof PackageLocation) {

                final boolean emptyExisting =
                        existing.getComment() == null || existing.getComment().isEmpty();
                final boolean emptyGiven = value.comment == null || value.comment.isEmpty();

                if (emptyGiven) {
                    if (log.isDebugEnabled()) {
                        log.debug("Skipping processing empty Package javadoc from [" + key + "]");
                    }
                    return;
                } else if (emptyExisting && log.isWarnEnabled()) {
                    log.warn("Overwriting empty Package javadoc from [" + key + "]");
                }
            } else {
                throw new IllegalArgumentException("Not processing duplicate SortableLocation [" + key + "]. "
                        + "\n Existing: " + existing
                        + ".\n Given: [" + value.comment + "]");
            }
        }

        map.put(key, new JavaDocData(value.comment, value.tags));
    }

    /**
     * The comment text and the tags of one JavaDoc block.
     */
    private static final class Doc {

        static final Doc EMPTY = new Doc(null, Collections.emptyList());

        final String comment;
        final List<Map.Entry<String, String>> tags;

        Doc(final String comment, final List<Map.Entry<String, String>> tags) {
            this.comment = comment;
            this.tags = tags;
        }
    }

    /**
     * Reads JavaDoc and annotation values from the analyzed sources.
     */
    private static final class Harvester {

        private final DocTrees trees;
        private final List<Diagnostic<? extends JavaFileObject>> errors;

        Harvester(final DocTrees trees, final List<Diagnostic<? extends JavaFileObject>> errors) {
            this.trees = trees;
            this.errors = errors;
        }

        /**
         * Tells whether javac reported an error within the given expression, such as a name that is ambiguous or
         * not in scope. Javac may still have picked a value for it, which is not one to rely on.
         */
        private boolean hasErrorWithin(final ExpressionTree expression, final CompilationUnitTree unit) {
            final long start = trees.getSourcePositions().getStartPosition(unit, expression);
            final long end = trees.getSourcePositions().getEndPosition(unit, expression);
            if (start == Diagnostic.NOPOS || end == Diagnostic.NOPOS) {
                return false;
            }
            for (Diagnostic<? extends JavaFileObject> current : errors) {
                if (current.getSource() != null
                        && current.getPosition() != Diagnostic.NOPOS
                        && current.getSource()
                                .toUri()
                                .equals(unit.getSourceFile().toUri())
                        && current.getPosition() >= start
                        && current.getPosition() <= end) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Splits the doc comment of the element at the path into its text and its tags.
         */
        Doc docOf(final TreePath path) {

            final String raw = trees.getDocComment(path);
            if (raw == null) {
                return Doc.EMPTY;
            }

            final StringBuilder comment = new StringBuilder();
            final List<Map.Entry<String, String>> tags = new ArrayList<>();
            String tagName = null;
            final StringBuilder tagValue = new StringBuilder();

            for (String text : raw.split("\r?\n", -1)) {

                // Drop the single space between the leading asterisk and the text of a line.
                final String line = text.startsWith(" ") ? text.substring(1) : text;
                final String stripped = line.stripLeading();
                if (stripped.length() > 1 && stripped.charAt(0) == '@' && Character.isLetter(stripped.charAt(1))) {
                    if (tagName != null) {
                        tags.add(new AbstractMap.SimpleEntry<>(
                                tagName, tagValue.toString().stripTrailing()));
                    }
                    int end = 1;
                    while (end < stripped.length() && !Character.isWhitespace(stripped.charAt(end))) {
                        end++;
                    }
                    tagName = stripped.substring(1, end);
                    tagValue.setLength(0);
                    tagValue.append(stripped.substring(end).stripLeading());
                } else if (tagName != null) {
                    tagValue.append('\n').append(line);
                } else {
                    comment.append(line).append('\n');
                }
            }
            if (tagName != null) {
                tags.add(new AbstractMap.SimpleEntry<>(
                        tagName, tagValue.toString().stripTrailing()));
            }

            return new Doc(comment.toString().strip(), tags);
        }

        /**
         * Finds the erased, fully qualified names of the parameter types of the method at the path.
         */
        List<String> parameterTypeNames(final TreePath methodPath) {
            final List<String> toReturn = new ArrayList<>();
            final MethodTree method = (MethodTree) methodPath.getLeaf();
            final Element element = trees.getElement(methodPath);
            final List<? extends VariableElement> parameters =
                    element instanceof ExecutableElement ? ((ExecutableElement) element).getParameters() : null;

            for (int i = 0; i < method.getParameters().size(); i++) {
                final TypeMirror type =
                        parameters == null ? null : parameters.get(i).asType();
                if (type != null && !isErroneous(type)) {
                    toReturn.add(erasedName(type));
                } else {
                    toReturn.add(writtenName(method.getParameters().get(i).getType(), methodPath.getCompilationUnit()));
                }
            }
            return toReturn;
        }

        private static boolean isErroneous(final TypeMirror type) {
            TypeMirror current = type;
            while (current.getKind() == TypeKind.ARRAY) {
                current = ((ArrayType) current).getComponentType();
            }
            return current.getKind() == TypeKind.ERROR;
        }

        /**
         * Names a type javac could not resolve: as written, with generics erased, and a simple name qualified by
         * the single-type import that declares it.
         */
        private String writtenName(final Tree type, final CompilationUnitTree unit) {
            String name = erasedName(type.toString().replace("...", "[]"));
            String dimensions = "";
            while (name.endsWith("[]")) {
                name = name.substring(0, name.length() - 2);
                dimensions += "[]";
            }
            if (name.indexOf('.') < 0) {
                for (ImportTree current : unit.getImports()) {
                    final String imported = current.getQualifiedIdentifier().toString();
                    if (!current.isStatic() && imported.endsWith("." + name)) {
                        name = imported;
                        break;
                    }
                }
            }
            return name + dimensions;
        }

        private String erasedName(final TypeMirror type) {
            return erasedName(type.toString());
        }

        private String erasedName(final String name) {
            final int generics = name.indexOf('<');
            return generics < 0 ? name : name.substring(0, generics) + name.substring(name.lastIndexOf('>') + 1);
        }

        boolean hasAnnotation(
                final Class<?> annotationType,
                final List<? extends AnnotationTree> annotations,
                final TreePath ownerPath,
                final CompilationUnitTree unit) {
            return findAnnotation(annotationType, annotations, ownerPath, unit) != null;
        }

        /**
         * Finds the value of the attribute with the supplied name within the first annotation of the given type.
         * The value is the one javac resolved; the raw expression is used only when javac could not resolve it.
         *
         * @return The value, or {@code null} if there is no such annotation, or the attribute is not given.
         */
        String annotationValue(
                final Class<?> annotationType,
                final String attributeName,
                final List<? extends AnnotationTree> annotations,
                final TreePath ownerPath,
                final CompilationUnitTree unit) {

            final AnnotationTree annotation = findAnnotation(annotationType, annotations, ownerPath, unit);
            if (annotation == null) {
                return null;
            }

            final ExpressionTree expression = attributeExpression(annotation, attributeName);
            if (expression == null) {
                return null;
            }

            // The value javac resolved, folding constants wherever they are declared.
            final AnnotationMirror mirror = mirrorOf(annotation, ownerPath);
            if (mirror != null && !hasErrorWithin(expression, unit)) {
                for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> current :
                        mirror.getElementValues().entrySet()) {
                    if (current.getKey().getSimpleName().contentEquals(attributeName)
                            && current.getValue().getValue() instanceof String) {
                        final String value = (String) current.getValue().getValue();
                        if (!ERROR_VALUE.equals(value)) {
                            return value;
                        }
                    }
                }
            }

            // Fall back to the expression as written in the source.
            if (expression instanceof LiteralTree && ((LiteralTree) expression).getValue() instanceof String) {
                return (String) ((LiteralTree) expression).getValue();
            }
            return expression.toString().trim();
        }

        private AnnotationTree findAnnotation(
                final Class<?> annotationType,
                final List<? extends AnnotationTree> annotations,
                final TreePath ownerPath,
                final CompilationUnitTree unit) {

            if (annotations == null) {
                return null;
            }
            for (AnnotationTree current : annotations) {
                if (isOfType(current, annotationType, ownerPath, unit)) {
                    return current;
                }
            }
            return null;
        }

        private boolean isOfType(
                final AnnotationTree annotation,
                final Class<?> annotationType,
                final TreePath ownerPath,
                final CompilationUnitTree unit) {

            final String fullName = annotationType.getName();

            // The type javac resolved.
            final AnnotationMirror mirror = mirrorOf(annotation, ownerPath);
            if (mirror != null) {
                final TypeMirror type = mirror.getAnnotationType();
                if (type.getKind() != TypeKind.ERROR) {
                    return type.toString().equals(fullName);
                }
            }

            // The type is not on the classpath: use its name as written, and the imports.
            final String written = annotation.getAnnotationType().toString();
            if (written.equals(fullName)) {
                return true;
            }
            if (!fullName.endsWith("." + written)) {
                return false;
            }
            final String packageName = fullName.substring(0, fullName.length() - written.length() - 1);
            for (ImportTree current : unit.getImports()) {
                if (current.isStatic()) {
                    continue;
                }
                final String imported = current.getQualifiedIdentifier().toString();
                if (imported.equals(fullName) || imported.equals(packageName + ".*")) {
                    return true;
                }
            }
            return false;
        }

        private AnnotationMirror mirrorOf(final AnnotationTree annotation, final TreePath ownerPath) {
            final Element owner = trees.getElement(ownerPath);
            // The type javac resolved the annotation to; none if it could not, as then it has no mirror either.
            final Element type = trees.getElement(new TreePath(ownerPath, annotation));
            if (owner == null || type == null) {
                return null;
            }
            for (AnnotationMirror current : owner.getAnnotationMirrors()) {
                if (type.equals(current.getAnnotationType().asElement())) {
                    return current;
                }
            }
            return null;
        }

        private static ExpressionTree attributeExpression(final AnnotationTree annotation, final String name) {
            for (ExpressionTree argument : annotation.getArguments()) {
                if (argument instanceof AssignmentTree) {
                    final AssignmentTree assignment = (AssignmentTree) argument;
                    if (assignment.getVariable().toString().equals(name)) {
                        return assignment.getExpression();
                    }
                } else if ("value".equals(name)) {
                    // The single-element form: @XmlEnumValue("x")
                    return argument;
                }
            }
            return null;
        }
    }

    /**
     * A Java source held in memory, after any Markdown comment conversion.
     */
    private static final class InMemorySource extends SimpleJavaFileObject {

        private final String content;

        InMemorySource(final URI uri, final String source) {
            super(uri, Kind.SOURCE);
            this.content = source.contains("///") ? MarkdownComments.toJavadoc(source) : source;
        }

        @Override
        public CharSequence getCharContent(final boolean ignoreEncodingErrors) {
            return content;
        }
    }

    /**
     * Standard read-only SearchableDocumentation implementation.
     */
    private static final class ReadOnlySearchableDocumentation implements SearchableDocumentation {

        // Internal state
        private final TreeMap<String, SortableLocation> keyMap;
        private final SortedMap<? extends SortableLocation, JavaDocData> valueMap;

        ReadOnlySearchableDocumentation(final SortedMap<SortableLocation, JavaDocData> valueMap) {
            this.valueMap = valueMap;
            this.keyMap = new TreeMap<>();
            for (SortableLocation key : valueMap.keySet()) {
                keyMap.put(key.getPath(), key);
            }
        }

        @Override
        public SortedSet<String> getPaths() {
            return Collections.unmodifiableSortedSet(keyMap.navigableKeySet());
        }

        @Override
        public JavaDocData getJavaDoc(final String path) {
            Validate.notNull(path, "path");
            final SortableLocation location = getLocation(path);
            return location == null ? null : valueMap.get(location);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends SortableLocation> T getLocation(final String path) {
            Validate.notNull(path, "path");
            return (T) keyMap.get(path);
        }

        @Override
        @SuppressWarnings("unchecked")
        public SortedMap<SortableLocation, JavaDocData> getAll() {
            return (SortedMap<SortableLocation, JavaDocData>) Collections.unmodifiableSortedMap(valueMap);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends SortableLocation> SortedMap<T, JavaDocData> getAll(final Class<T> type) {
            Validate.notNull(type, "type");
            final SortedMap<T, JavaDocData> toReturn = new TreeMap<>();
            for (Map.Entry<? extends SortableLocation, JavaDocData> current : valueMap.entrySet()) {
                if (type == current.getKey().getClass()) {
                    toReturn.put((T) current.getKey(), current.getValue());
                }
            }
            return toReturn;
        }
    }
}
