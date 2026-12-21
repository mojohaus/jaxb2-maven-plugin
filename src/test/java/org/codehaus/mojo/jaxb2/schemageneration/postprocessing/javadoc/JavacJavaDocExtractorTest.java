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

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.ClassLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.FieldLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.MethodLocation;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.PackageLocation;
import org.codehaus.mojo.jaxb2.shared.FileSystemUtilities;
import org.codehaus.mojo.jaxb2.shared.Validate;
import org.codehaus.mojo.jaxb2.shared.filters.Filter;
import org.codehaus.mojo.jaxb2.shared.filters.Filters;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.PatternFileFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>, jGuru Europe AB
 */
class JavacJavaDocExtractorTest {

    // Shared state
    private File javaDocBasicDir;
    private File javaDocAnnotatedDir;
    private File javaDocEnumsDir;
    private File javaDocXmlWrappersDir;
    // Directory holding Java sources with JDK 23 Markdown /// documentation comments (issue #404).
    private File javaDocMarkdownDir;
    private BufferingLog log;

    @BeforeEach
    void setupSharedState() {

        log = new BufferingLog(BufferingLog.LogLevel.DEBUG);

        // Find the desired directory
        final URL dirURL = getClass().getClassLoader().getResource("testdata/schemageneration/javadoc/basic");
        this.javaDocBasicDir = new File(dirURL.getPath());
        assertTrue(javaDocBasicDir.exists() && javaDocBasicDir.isDirectory());

        final URL annotatedDirURL =
                getClass().getClassLoader().getResource("testdata/schemageneration/javadoc/annotated");
        this.javaDocAnnotatedDir = new File(annotatedDirURL.getPath());
        assertTrue(javaDocAnnotatedDir.exists() && javaDocAnnotatedDir.isDirectory());

        final URL enumsDirURL = getClass().getClassLoader().getResource("testdata/schemageneration/javadoc/enums");
        this.javaDocEnumsDir = new File(enumsDirURL.getPath());
        assertTrue(javaDocEnumsDir.exists() && javaDocEnumsDir.isDirectory());

        final URL wrappersDirURL =
                getClass().getClassLoader().getResource("testdata/schemageneration/javadoc/xmlwrappers");
        this.javaDocXmlWrappersDir = new File(wrappersDirURL.getPath());
        assertTrue(javaDocXmlWrappersDir.exists() && javaDocXmlWrappersDir.isDirectory());

        // Set up the directory with JDK 23 Markdown /// documentation comments.
        final URL markdownDirURL =
                getClass().getClassLoader().getResource("testdata/schemageneration/javadoc/markdown");
        this.javaDocMarkdownDir = new File(markdownDirURL.getPath());
        assertTrue(javaDocMarkdownDir.exists() && javaDocMarkdownDir.isDirectory());
    }

    @Test
    void validateLogStatementsDuringProcessing() {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);
        final List<Path> sourceDirs = List.of(javaDocBasicDir.toPath());
        final List<File> sourceFiles = toFiles(FileSystemUtilities.resolveRecursively(sourceDirs, null, log));

        // Act
        unitUnderTest.addSourceFiles(sourceFiles);
        final SearchableDocumentation ignoredResult = unitUnderTest.process();

        // Assert
        final SortedMap<String, Throwable> logBuffer = log.getLogBuffer();
        final List<String> keys = new ArrayList<>(logBuffer.keySet());

        /*
         * 000: (DEBUG) Accepted file [/Users/lj/Development/Projects/Codehaus/github_jaxb2_plugin/target/test-classes/testdata/schemageneration/javadoc/basic/NodeProcessor.java],
         * 001: (INFO) Processing [1] java sources.,
         * 002: (DEBUG) Added package-level JavaDoc for [basic],
         * 003: (DEBUG) Added class-level JavaDoc for [basic.NodeProcessor],
         * 004: (DEBUG) Added method-level JavaDoc for [basic.NodeProcessor#accept(org.w3c.dom.Node)],
         * 005: (DEBUG) Added method-level JavaDoc for [basic.NodeProcessor#process(org.w3c.dom.Node)]]
         */
        assertEquals(6, keys.size());
        assertEquals("001: (INFO) Processing [1] java sources.", keys.get(1));
        assertEquals("002: (DEBUG) Added package-level JavaDoc for [basic]", keys.get(2));
        assertEquals("003: (DEBUG) Added class-level JavaDoc for [basic.NodeProcessor]", keys.get(3));
        assertEquals(
                "004: (DEBUG) Added method-level JavaDoc for [basic.NodeProcessor#accept(org.w3c.dom.Node)]",
                keys.get(4));
        assertEquals(
                "005: (DEBUG) Added method-level JavaDoc for [basic.NodeProcessor#process(org.w3c.dom.Node)]",
                keys.get(5));
    }

    @Test
    @Disabled
    void validateExtractingXmlAnnotatedName() throws Exception {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);

        // Act
        final SearchableDocumentation result = getSearchableDocumentationFor(unitUnderTest, 2, javaDocAnnotatedDir);

        // Assert
        final String prefix = "testdata.schemageneration.javadoc.annotated.";
        final String fieldAccessPrefix = prefix + "AnnotatedXmlNameAnnotatedClassWithFieldAccessTypeName#";
        final String methodAccessPrefix = prefix + "AnnotatedXmlNameAnnotatedClassWithMethodAccessTypeName#";

        // First, check the field-annotated class.
        final SortableLocation stringFieldLocation = result.getLocation(fieldAccessPrefix + "annotatedStringField");
        final SortableLocation integerFieldLocation = result.getLocation(fieldAccessPrefix + "annotatedIntegerField");
        final SortableLocation stringMethodLocation = result.getLocation(fieldAccessPrefix + "getStringField()");
        final SortableLocation integerMethodLocation = result.getLocation(fieldAccessPrefix + "getIntegerField()");

        assertInstanceOf(FieldLocation.class, stringFieldLocation);
        assertInstanceOf(FieldLocation.class, integerFieldLocation);
        assertInstanceOf(MethodLocation.class, stringMethodLocation);
        assertInstanceOf(MethodLocation.class, integerMethodLocation);

        assertNull(stringMethodLocation.getAnnotationRenamedTo());
        assertNull(integerMethodLocation.getAnnotationRenamedTo());
        assertEquals("annotatedStringField", stringFieldLocation.getAnnotationRenamedTo());
        assertEquals("annotatedIntegerField", integerFieldLocation.getAnnotationRenamedTo());

        assertEquals(
                JavaDocData.NO_COMMENT,
                result.getJavaDoc(stringMethodLocation.getPath()).getComment());
        assertEquals(
                JavaDocData.NO_COMMENT,
                result.getJavaDoc(integerMethodLocation.getPath()).getComment());
        assertEquals(
                "This is a string field.",
                result.getJavaDoc(stringFieldLocation.getPath()).getComment());
        assertEquals(
                "This is an integer field.",
                result.getJavaDoc(integerFieldLocation.getPath()).getComment());

        // Secondly, check the method-annotated class.
        final SortableLocation stringFieldLocation2 = result.getLocation(methodAccessPrefix + "stringField");
        final SortableLocation integerFieldLocation2 = result.getLocation(methodAccessPrefix + "integerField");
        final SortableLocation stringMethodLocation2 =
                result.getLocation(methodAccessPrefix + "annotatedStringMethod()");
        final SortableLocation integerMethodLocation2 =
                result.getLocation(methodAccessPrefix + "annotatedIntegerMethod()");

        assertInstanceOf(FieldLocation.class, stringFieldLocation2);
        assertInstanceOf(FieldLocation.class, integerFieldLocation2);
        assertInstanceOf(MethodLocation.class, stringMethodLocation2);
        assertInstanceOf(MethodLocation.class, integerMethodLocation2);

        assertNull(stringFieldLocation2.getAnnotationRenamedTo());
        assertNull(integerFieldLocation2.getAnnotationRenamedTo());
        assertEquals("annotatedStringMethod", stringMethodLocation2.getAnnotationRenamedTo());
        assertEquals("annotatedIntegerMethod", integerMethodLocation2.getAnnotationRenamedTo());

        assertEquals(
                "Getter for the stringField.",
                result.getJavaDoc(stringMethodLocation2.getPath()).getComment());
        assertEquals(
                "Getter for the integerField.",
                result.getJavaDoc(integerMethodLocation2.getPath()).getComment());
        assertEquals(
                JavaDocData.NO_COMMENT,
                result.getJavaDoc(stringFieldLocation2.getPath()).getComment());
        assertEquals(
                JavaDocData.NO_COMMENT,
                result.getJavaDoc(integerFieldLocation2.getPath()).getComment());
    }

    @Test
    @Disabled
    void validateJavaDocsForXmlEnumsAreCorrectlyApplied() {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);

        // Act
        final SearchableDocumentation result = getSearchableDocumentationFor(unitUnderTest, 3, javaDocEnumsDir);
        final MapWrapper mapWrapper = new MapWrapper(result);

        // Assert
        assertEquals(21, mapWrapper.sortableLocations2JavaDocDataMap.size());

        final List<String> paths = Arrays.asList(
                "enums",
                "enums.AmericanCoin",
                "enums.AmericanCoin#1",
                "enums.AmericanCoin#5",
                "enums.AmericanCoin#10",
                "enums.AmericanCoin#25",
                "enums.AmericanCoin#getValue()",
                "enums.AmericanCoin#value",
                "enums.ExampleEnumHolder",
                "enums.ExampleEnumHolder#coins",
                "enums.ExampleEnumHolder#foodPreferences",
                "enums.ExampleEnumHolder#getCoins()",
                "enums.ExampleEnumHolder#getFoodPreferences()",
                "enums.FoodPreference",
                "enums.FoodPreference#LACTO_VEGETARIAN",
                "enums.FoodPreference#NONE",
                "enums.FoodPreference#VEGAN",
                "enums.FoodPreference#isMeatEater()",
                "enums.FoodPreference#isMilkDrinker()",
                "enums.FoodPreference#meatEater",
                "enums.FoodPreference#milkDrinker");
        for (String current : paths) {
            assertTrue(
                    mapWrapper.path2LocationMap.keySet().contains(current.trim()),
                    "Required path [" + current + "] not found.");
        }

        // Finally, validate that the injected XML document comments
        // match the expected/corresponding JavaDoc comments.
        mapWrapper.validateJavaDocCommentText(
                "Simple enumeration example defining some Food preferences.", "enums.FoodPreference");

        mapWrapper.validateJavaDocCommentText(
                "No special food preferences; eats everything.", "enums.FoodPreference#NONE");

        mapWrapper.validateJavaDocCommentText(
                "Vegan who will neither eat meats nor drink milk.", "enums.FoodPreference#VEGAN");

        mapWrapper.validateJavaDocCommentText(
                "Vegetarian who will not eat meats, but drinks milk.", "enums.FoodPreference#LACTO_VEGETARIAN");

        mapWrapper.validateJavaDocCommentText("A Penny, worth 1 cent.", "enums.AmericanCoin#1");

        mapWrapper.validateJavaDocCommentText("A Nickel, worth 5 cents.", "enums.AmericanCoin#5");

        mapWrapper.validateJavaDocCommentText("A Dime, worth 10 cents.", "enums.AmericanCoin#10");

        mapWrapper.validateJavaDocCommentText("A Quarter, worth 25 cents.", "enums.AmericanCoin#25");
    }

    @Test
    @Disabled
    void validateJavaDocsForXmlWrapperAnnotatedFieldsAndMethodsAreCorrectlyApplied() throws Exception {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);

        // Act
        final SearchableDocumentation result = getSearchableDocumentationFor(unitUnderTest, 2, javaDocXmlWrappersDir);
        final MapWrapper mapWrapper = new MapWrapper(result);

        // Assert
        assertEquals(11, mapWrapper.sortableLocations2JavaDocDataMap.size());

        final String packagePrefix = "org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.wrappers";
        final List<String> paths = new ArrayList<>();
        for (String current : Arrays.asList(
                "",
                ".ExampleXmlWrapperUsingFieldAccess",
                ".ExampleXmlWrapperUsingFieldAccess#foobar",
                ".ExampleXmlWrapperUsingFieldAccess#getIntegerSet()",
                ".ExampleXmlWrapperUsingFieldAccess#getStrings()",
                ".ExampleXmlWrapperUsingFieldAccess#integerSet",
                ".ExampleXmlWrapperUsingMethodAccess",
                ".ExampleXmlWrapperUsingMethodAccess#foobar()",
                ".ExampleXmlWrapperUsingMethodAccess#getMethodIntegerSet()",
                ".ExampleXmlWrapperUsingMethodAccess#methodIntegerSet",
                ".ExampleXmlWrapperUsingMethodAccess#methodStrings")) {
            paths.add(packagePrefix + current);
        }

        for (String current : paths) {
            assertTrue(
                    mapWrapper.path2LocationMap.keySet().contains(current.trim()),
                    "Required path [" + current + "] not found.");
        }

        mapWrapper.validateJavaDocCommentText(
                "List containing some strings.", packagePrefix + ".ExampleXmlWrapperUsingFieldAccess#foobar");

        mapWrapper.validateJavaDocCommentText(
                "SortedSet containing Integers.", packagePrefix + ".ExampleXmlWrapperUsingFieldAccess#integerSet");

        mapWrapper.validateJavaDocCommentText(
                "List containing some methodStrings.", packagePrefix + ".ExampleXmlWrapperUsingMethodAccess#foobar()");

        mapWrapper.validateJavaDocCommentText(
                "SortedSet containing Integers.",
                packagePrefix + ".ExampleXmlWrapperUsingMethodAccess#getMethodIntegerSet()");
    }

    @Test
    void validatePathsFromProcessing() {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);

        // Act
        final SearchableDocumentation result = getSearchableDocumentationFor(unitUnderTest, 1, javaDocBasicDir);

        // Assert
        final ArrayList<SortableLocation> sortableLocations =
                new ArrayList<>(result.getAll().keySet());
        assertEquals(4, sortableLocations.size());

        final List<String> paths = new ArrayList<>(result.getPaths());
        assertEquals(4, paths.size());
        assertEquals("basic", paths.get(0));
        assertEquals("basic.NodeProcessor", paths.get(1));
        assertEquals("basic.NodeProcessor#accept(org.w3c.dom.Node)", paths.get(2));
        assertEquals("basic.NodeProcessor#process(org.w3c.dom.Node)", paths.get(3));
    }

    @Test
    void validateJavaDocDataFromProcessing() {

        // Assemble
        final String basicPackagePath = "basic";
        final String nodeProcessorClassPath = "basic.NodeProcessor";
        final String acceptMethodPath = "basic.NodeProcessor#accept(org.w3c.dom.Node)";
        final String processMethodPath = "basic.NodeProcessor#process(org.w3c.dom.Node)";

        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);
        final List<Path> sourceDirs = List.of(javaDocBasicDir.toPath());
        final List<File> sourceFiles = toFiles(FileSystemUtilities.resolveRecursively(sourceDirs, null, log));

        // Act
        unitUnderTest.addSourceFiles(sourceFiles);
        final SearchableDocumentation result = unitUnderTest.process();

        // Assert
        /*
        +=================
        | Comment:
        | No JavaDoc tags.
        +=================
        */
        final SortableLocation packageLocation = result.getLocation(basicPackagePath);
        final JavaDocData basicPackageJavaDoc = result.getJavaDoc(basicPackagePath);
        assertInstanceOf(PackageLocation.class, packageLocation);

        final PackageLocation castPackageLocation = (PackageLocation) packageLocation;
        assertEquals("basic", castPackageLocation.getPackageName());
        assertEquals(JavaDocData.NO_COMMENT, basicPackageJavaDoc.getComment());
        assertEquals(0, basicPackageJavaDoc.getTag2ValueMap().size());

        /*
        +=================
        | Comment: Processor/visitor pattern specification for DOM Nodes.
        | 2 JavaDoc tags ...
        | author: <a href="mailto:lj@jguru.se">Lennart J&ouml;relid</a>, Mr. Foo
        | see: org.w3c.dom.Node
        +=================
        */
        final SortableLocation classLocation = result.getLocation(nodeProcessorClassPath);
        final JavaDocData nodeProcessorClassJavaDoc = result.getJavaDoc(nodeProcessorClassPath);
        assertInstanceOf(ClassLocation.class, classLocation);

        final ClassLocation castClassLocation = (ClassLocation) classLocation;
        assertEquals("basic", castClassLocation.getPackageName());
        assertEquals("NodeProcessor", castClassLocation.getClassName());
        assertEquals("Processor/visitor pattern specification for DOM Nodes.", nodeProcessorClassJavaDoc.getComment());

        final SortedMap<String, String> classTag2ValueMap = nodeProcessorClassJavaDoc.getTag2ValueMap();
        assertEquals(2, classTag2ValueMap.size());
        assertEquals("org.w3c.dom.Node", classTag2ValueMap.get("see"));
        assertEquals(
                "<a href=\"mailto:lj@jguru.se\">Lennart J&ouml;relid</a>, Mr. Foo", classTag2ValueMap.get("author"));

        /*
        +=================
        | Comment: Defines if this visitor should process the provided node.
        | 2 JavaDoc tags ...
        | param: aNode The DOM node to process.
        | return: <code>true</code> if the provided Node should be processed by this NodeProcessor.
        +=================
        */
        final SortableLocation acceptMethodLocation = result.getLocation(acceptMethodPath);
        final JavaDocData acceptMethodClassJavaDoc = result.getJavaDoc(acceptMethodPath);
        assertInstanceOf(MethodLocation.class, acceptMethodLocation);

        final MethodLocation castMethodLocation = (MethodLocation) acceptMethodLocation;
        assertEquals("basic", castMethodLocation.getPackageName());
        assertEquals("NodeProcessor", castMethodLocation.getClassName());
        assertEquals("(org.w3c.dom.Node)", castMethodLocation.getParametersAsString());
        assertEquals(
                "Defines if this visitor should process the provided node.", acceptMethodClassJavaDoc.getComment());

        final SortedMap<String, String> methodTag2ValueMap = acceptMethodClassJavaDoc.getTag2ValueMap();
        assertEquals(2, methodTag2ValueMap.size());
        assertEquals("aNode The DOM node to process.", methodTag2ValueMap.get("param"));
        assertEquals(
                "<code>true</code> if the provided Node should be processed by this NodeProcessor.",
                methodTag2ValueMap.get("return"));
    }

    @Test
    void validateXmlTypeConstantName(@TempDir File tempDir) throws Exception {
        // Assemble
        final String javaCode = "package com.example;\n"
                + "import jakarta.xml.bind.annotation.XmlType;\n"
                + "/**\n"
                + " * Class documentation.\n"
                + " */\n"
                + "@XmlType(name = MyAnnotatedClass.CUSTOM_NAME)\n"
                + "public class MyAnnotatedClass {\n"
                + "    public static final String CUSTOM_NAME = \"MyCustomXmlType\";\n"
                + "}\n";
        File javaFile = new File(tempDir, "MyAnnotatedClass.java");
        Files.write(javaFile.toPath(), javaCode.getBytes(StandardCharsets.UTF_8));

        JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("UTF-8");
        extractor.addSourceFiles(List.of(javaFile));

        // Act
        SearchableDocumentation result = extractor.process();

        // Assert
        ClassLocation loc = result.getLocation("com.example.MyCustomXmlType");
        assertNotNull(loc);
        assertEquals("MyCustomXmlType", loc.getClassName());
        assertEquals("MyCustomXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateXmlTypeConstantFromExternalClass(@TempDir File tempDir) throws Exception {
        // Assemble
        final String constCode = "package com.example;\n"
                + "public class Constants {\n"
                + "    public static final String EXTERNAL_NAME = \"ExternalXmlType\";\n"
                + "}\n";
        final String classCode = "package com.example;\n"
                + "import jakarta.xml.bind.annotation.XmlType;\n"
                + "/**\n"
                + " * Class documentation.\n"
                + " */\n"
                + "@XmlType(name = Constants.EXTERNAL_NAME)\n"
                + "public class MyClass {\n"
                + "}\n";
        File constFile = new File(tempDir, "Constants.java");
        File classFile = new File(tempDir, "MyClass.java");
        Files.write(constFile.toPath(), constCode.getBytes(StandardCharsets.UTF_8));
        Files.write(classFile.toPath(), classCode.getBytes(StandardCharsets.UTF_8));

        JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("UTF-8");
        extractor.addSourceFiles(Arrays.asList(constFile, classFile));

        // Act
        SearchableDocumentation result = extractor.process();

        // Assert
        ClassLocation loc = result.getLocation("com.example.ExternalXmlType");
        assertNotNull(loc);
        assertEquals("ExternalXmlType", loc.getClassName());
        assertEquals("ExternalXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateXmlElementAndAttributeConstantName(@TempDir File tempDir) throws Exception {
        // Assemble
        final String javaCode = "package com.example;\n"
                + "import jakarta.xml.bind.annotation.XmlType;\n"
                + "import jakarta.xml.bind.annotation.XmlElement;\n"
                + "import jakarta.xml.bind.annotation.XmlAttribute;\n"
                + "@XmlType\n"
                + "public class MyElementClass {\n"
                + "    public static final String ELEM_NAME = \"customElement\";\n"
                + "    public static final String ATTR_NAME = \"customAttribute\";\n"
                + "    @XmlElement(name = ELEM_NAME)\n"
                + "    private String aField;\n"
                + "    @XmlAttribute(name = ATTR_NAME)\n"
                + "    private int anAttr;\n"
                + "}\n";
        File javaFile = new File(tempDir, "MyElementClass.java");
        Files.write(javaFile.toPath(), javaCode.getBytes(StandardCharsets.UTF_8));

        JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("UTF-8");
        extractor.addSourceFiles(List.of(javaFile));

        // Act
        SearchableDocumentation result = extractor.process();

        // Assert
        FieldLocation elemLoc = result.getLocation("com.example.MyElementClass#customElement");
        assertNotNull(elemLoc, "Should find field by customElement name");
        assertEquals("customElement", elemLoc.getAnnotationRenamedTo());

        FieldLocation attrLoc = result.getLocation("com.example.MyElementClass#customAttribute");
        assertNotNull(attrLoc, "Should find field by customAttribute name");
        assertEquals("customAttribute", attrLoc.getAnnotationRenamedTo());
    }

    @Test
    void validateConcatenatedConstantName(@TempDir File tempDir) throws Exception {
        // Assemble
        final String javaCode = "package com.example;\n"
                + "import jakarta.xml.bind.annotation.XmlType;\n"
                + "@XmlType(name = \"Prefix_\" + MyConcatClass.SUFFIX)\n"
                + "public class MyConcatClass {\n"
                + "    public static final String SUFFIX = \"CustomSuffix\";\n"
                + "}\n";
        File javaFile = new File(tempDir, "MyConcatClass.java");
        Files.write(javaFile.toPath(), javaCode.getBytes(StandardCharsets.UTF_8));

        JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("UTF-8");
        extractor.addSourceFiles(List.of(javaFile));

        // Act
        SearchableDocumentation result = extractor.process();

        // Assert
        ClassLocation loc = result.getLocation("com.example.Prefix_CustomSuffix");
        assertNotNull(loc);
        assertEquals("Prefix_CustomSuffix", loc.getClassName());
        assertEquals("Prefix_CustomSuffix", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateStaticallyImportedConstantName(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"StaticXmlType\";\n" + "}\n",
                "StaticUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "import static com.other.OtherNames.STATIC_NAME;\n" + "@XmlType(name = STATIC_NAME)\n"
                        + "public class StaticUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.StaticXmlType");
        assertNotNull(loc, "Expected a location for com.example.StaticXmlType in " + result.getPaths());
        assertEquals("StaticXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateConstantFromStaticWildcardImport(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"StaticXmlType\";\n" + "}\n",
                "WildcardUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "import static com.other.OtherNames.*;\n" + "@XmlType(name = STATIC_NAME)\n"
                        + "public class WildcardUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.StaticXmlType");
        assertNotNull(loc, "Expected a location for com.example.StaticXmlType in " + result.getPaths());
        assertEquals("StaticXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateSingleStaticImportShadowsStaticWildcardImport(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"WildcardXmlType\";\n" + "}\n",
                "SingleNames.java",
                "package com.single;\n" + "public class SingleNames {\n"
                        + "    public static final String STATIC_NAME = \"SingleXmlType\";\n" + "}\n",
                "ShadowUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "import static com.other.OtherNames.*;\n"
                        + "import static com.single.SingleNames.STATIC_NAME;\n" + "@XmlType(name = STATIC_NAME)\n"
                        + "public class ShadowUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.SingleXmlType");
        assertNotNull(loc, "Expected a location for com.example.SingleXmlType in " + result.getPaths());
        assertEquals("SingleXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateAmbiguousStaticWildcardImportIsNotResolved(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"OtherXmlType\";\n" + "}\n",
                "MoreNames.java",
                "package com.more;\n" + "public class MoreNames {\n"
                        + "    public static final String STATIC_NAME = \"MoreXmlType\";\n" + "}\n",
                "AmbiguousUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "import static com.other.OtherNames.*;\n" + "import static com.more.MoreNames.*;\n"
                        + "@XmlType(name = STATIC_NAME)\n" + "public class AmbiguousUser {\n" + "}\n");

        assertNull(result.getLocation("com.example.OtherXmlType"), "Ambiguous name resolved: " + result.getPaths());
        assertNull(result.getLocation("com.example.MoreXmlType"), "Ambiguous name resolved: " + result.getPaths());
    }

    @Test
    void validateHiddenFieldInSecondStaticWildcardImportIsNotAmbiguous(@TempDir File tempDir) throws Exception {
        // A private field, or an instance field, cannot be statically imported, so only OtherNames.STATIC_NAME counts.
        for (String hidden : List.of("private static final", "public final")) {
            final File dir = new File(tempDir, hidden.replace(' ', '-'));
            assertTrue(dir.mkdirs());
            final SearchableDocumentation result = extract(
                    dir,
                    "OtherNames.java",
                    "package com.other;\n" + "public class OtherNames {\n"
                            + "    public static final String STATIC_NAME = \"OtherXmlType\";\n" + "}\n",
                    "MoreNames.java",
                    "package com.more;\n" + "public class MoreNames {\n" + "    " + hidden
                            + " String STATIC_NAME = \"MoreXmlType\";\n" + "}\n",
                    "ImportUser.java",
                    "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                            + "import static com.other.OtherNames.*;\n" + "import static com.more.MoreNames.*;\n"
                            + "@XmlType(name = STATIC_NAME)\n" + "public class ImportUser {\n" + "}\n");

            final ClassLocation loc = result.getLocation("com.example.OtherXmlType");
            assertNotNull(
                    loc, "With a " + hidden + " field, expected com.example.OtherXmlType in " + result.getPaths());
            assertEquals("OtherXmlType", loc.getAnnotationRenamedTo());
        }
    }

    @Test
    void validateQualifiedConstantFromTypeWildcardImport(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"ImportedXmlType\";\n" + "}\n",
                "WildcardTypeUser.java",
                "package com.example;\n" + "import com.other.*;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = OtherNames.IMPORTED)\n" + "public class WildcardTypeUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.ImportedXmlType");
        assertNotNull(loc, "Expected a location for com.example.ImportedXmlType in " + result.getPaths());
        assertEquals("ImportedXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateSingleTypeImportShadowsTypeWildcardImport(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"WildcardXmlType\";\n" + "}\n",
                "com/single/OtherNames.java",
                "package com.single;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"SingleXmlType\";\n" + "}\n",
                "ShadowTypeUser.java",
                "package com.example;\n" + "import com.other.*;\n" + "import com.single.OtherNames;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n" + "@XmlType(name = OtherNames.IMPORTED)\n"
                        + "public class ShadowTypeUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.SingleXmlType");
        assertNotNull(loc, "Expected a location for com.example.SingleXmlType in " + result.getPaths());
        assertEquals("SingleXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateSamePackageTypeShadowsTypeWildcardImport(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"WildcardXmlType\";\n" + "}\n",
                "com/example/OtherNames.java",
                "package com.example;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"SamePackageXmlType\";\n" + "}\n",
                "SamePackageUser.java",
                "package com.example;\n" + "import com.other.*;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = OtherNames.IMPORTED)\n" + "public class SamePackageUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.SamePackageXmlType");
        assertNotNull(loc, "Expected a location for com.example.SamePackageXmlType in " + result.getPaths());
        assertEquals("SamePackageXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateAmbiguousTypeWildcardImportIsNotResolved(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"OtherXmlType\";\n" + "}\n",
                "com/more/OtherNames.java",
                "package com.more;\n" + "public class OtherNames {\n"
                        + "    public static final String IMPORTED = \"MoreXmlType\";\n" + "}\n",
                "AmbiguousTypeUser.java",
                "package com.example;\n" + "import com.other.*;\n" + "import com.more.*;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n" + "@XmlType(name = OtherNames.IMPORTED)\n"
                        + "public class AmbiguousTypeUser {\n" + "}\n");

        assertNull(result.getLocation("com.example.OtherXmlType"), "Ambiguous type resolved: " + result.getPaths());
        assertNull(result.getLocation("com.example.MoreXmlType"), "Ambiguous type resolved: " + result.getPaths());
    }

    @Test
    void validateNonPublicClassIsNotImportedOnDemand(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "class OtherNames {\n"
                        + "    public static final String IMPORTED = \"HiddenXmlType\";\n" + "}\n",
                "HiddenTypeUser.java",
                "package com.example;\n" + "import com.other.*;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n" + "@XmlType(name = OtherNames.IMPORTED)\n"
                        + "public class HiddenTypeUser {\n" + "}\n");

        assertNull(result.getLocation("com.example.HiddenXmlType"), "Non-public class resolved: " + result.getPaths());
    }

    @Test
    void validateConstantFromImportedClassInAnotherPackage(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"StaticXmlType\";\n"
                        + "    public static final String IMPORTED = \"ImportedXmlType\";\n"
                        + "    public static final String QUALIFIED = \"QualifiedXmlType\";\n" + "}\n",
                "ImportUser.java",
                "package com.example;\n" + "import com.other.OtherNames;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n" + "@XmlType(name = OtherNames.IMPORTED)\n"
                        + "public class ImportUser {\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.ImportedXmlType");
        assertNotNull(loc, "Expected a location for com.example.ImportedXmlType in " + result.getPaths());
        assertEquals("ImportedXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateFullyQualifiedConstantName(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "OtherNames.java",
                "package com.other;\n" + "public class OtherNames {\n"
                        + "    public static final String STATIC_NAME = \"StaticXmlType\";\n"
                        + "    public static final String IMPORTED = \"ImportedXmlType\";\n"
                        + "    public static final String QUALIFIED = \"QualifiedXmlType\";\n" + "}\n",
                "QualifiedUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = com.other.OtherNames.QUALIFIED)\n" + "public class QualifiedUser {\n"
                        + "}\n");

        final ClassLocation loc = result.getLocation("com.example.QualifiedXmlType");
        assertNotNull(loc, "Expected a location for com.example.QualifiedXmlType in " + result.getPaths());
        assertEquals("QualifiedXmlType", loc.getAnnotationRenamedTo());
    }

    /**
     * An annotation on a class is not in the scope of the members of that class, so javac cannot resolve
     * {@code Holder} here, and the source does not compile. The extractor keeps the expression as written, and resolves the name once it is qualified by the enclosing class.
     */
    @Test
    void validateConstantFromNestedClass(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation unresolved = extract(
                tempDir,
                "NestedUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = Holder.NESTED)\n" + "public class NestedUser {\n"
                        + "    public static class Holder {\n"
                        + "        public static final String NESTED = \"NestedXmlType\";\n" + "    }\n" + "}\n");

        final ClassLocation raw = unresolved.getLocation("com.example.Holder.NESTED");
        assertNotNull(raw, "Expected the expression as written in " + unresolved.getPaths());
        assertEquals("Holder.NESTED", raw.getAnnotationRenamedTo());

        final File qualifiedDir = new File(tempDir, "qualified");
        assertTrue(qualifiedDir.mkdirs());
        final SearchableDocumentation qualified = extract(
                qualifiedDir,
                "QualifiedNestedUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = QualifiedNestedUser.Holder.NESTED)\n"
                        + "public class QualifiedNestedUser {\n" + "    public static class Holder {\n"
                        + "        public static final String NESTED = \"NestedXmlType\";\n" + "    }\n" + "}\n");

        final ClassLocation loc = qualified.getLocation("com.example.NestedXmlType");
        assertNotNull(loc, "Expected a location for com.example.NestedXmlType in " + qualified.getPaths());
        assertEquals("NestedXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateChainedConstantName(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "ChainedUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = ChainedUser.NAME)\n" + "public class ChainedUser {\n"
                        + "    public static final String NAME = BASE;\n"
                        + "    public static final String BASE = \"ChainedXmlType\";\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.ChainedXmlType");
        assertNotNull(loc, "Expected a location for com.example.ChainedXmlType in " + result.getPaths());
        assertEquals("ChainedXmlType", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateConstantInitializedByConcatenatedLiterals(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "InitUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = InitUser.NAME)\n" + "public class InitUser {\n"
                        + "    public static final String NAME = \"Concat\" + \"Initializer\";\n" + "}\n");

        final ClassLocation loc = result.getLocation("com.example.ConcatInitializer");
        assertNotNull(loc, "Expected a location for com.example.ConcatInitializer in " + result.getPaths());
        assertEquals("ConcatInitializer", loc.getAnnotationRenamedTo());
    }

    @Test
    void validateSourcesAreReadInTheConfiguredEncoding(@TempDir File tempDir) throws Exception {
        // Assemble: a Latin-1 source, with both a traditional and a Markdown documentation comment.
        final File javaFile = writeLatin1Source(tempDir);

        // Act
        final JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("ISO-8859-1");
        extractor.addSourceFiles(List.of(javaFile));
        final SearchableDocumentation result = extractor.process();

        // Assert
        assertLatin1CommentsDecoded(result);
    }

    @Test
    void validateSourceUrlsAreReadInTheConfiguredEncoding(@TempDir File tempDir) throws Exception {
        // Assemble
        final File javaFile = writeLatin1Source(tempDir);

        // Act
        final JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("ISO-8859-1");
        extractor.addSourceURLs(List.of(javaFile.toURI().toURL()));
        final SearchableDocumentation result = extractor.process();

        // Assert
        assertLatin1CommentsDecoded(result);
    }

    private static File writeLatin1Source(final File tempDir) throws IOException {
        final String javaCode = "package com.example;\n"
                + "/** Caf\u00e9 class. */\n"
                + "public class Latin1 {\n"
                + "    /// Caf\u00e9 field.\n"
                + "    private String name;\n"
                + "}\n";
        final File javaFile = new File(tempDir, "Latin1.java");
        Files.write(javaFile.toPath(), javaCode.getBytes(StandardCharsets.ISO_8859_1));
        return javaFile;
    }

    private static void assertLatin1CommentsDecoded(final SearchableDocumentation result) {
        assertEquals("Caf\u00e9 class.", result.getJavaDoc("com.example.Latin1").getComment());
        assertEquals(
                "Caf\u00e9 field.", result.getJavaDoc("com.example.Latin1#name").getComment());
    }

    @Test
    void validateUnresolvableAnnotationBeforeXmlElementDoesNotHideItsName(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Aligned.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlElement;\n"
                        + "public class Aligned {\n" + "    /** Doc. */\n"
                        + "    @org.unknown.Missing\n" + "    @XmlElement(name = \"named\")\n"
                        + "    public String field;\n" + "}\n");

        final FieldLocation loc = result.getLocation("com.example.Aligned#named");
        assertNotNull(loc, "Unexpected paths " + result.getPaths());
        assertEquals("named", loc.getAnnotationRenamedTo());
        assertEquals("Doc.", result.getJavaDoc(loc.getPath()).getComment());
    }

    @Test
    void validateMethodParameterTypeImportedButNotOnTheClasspath(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Imported.java",
                "package com.example;\n" + "import org.unknown.Thing;\n" + "import java.util.List;\n"
                        + "public class Imported {\n" + "    /** Takes things. */\n"
                        + "    public void take(Thing one, List<Thing> many, Thing[] array) {}\n" + "}\n");

        final JavaDocData data =
                result.getJavaDoc("com.example.Imported#take(org.unknown.Thing,java.util.List,org.unknown.Thing[])");
        assertNotNull(data, "Unexpected paths " + result.getPaths());
        assertEquals("Takes things.", data.getComment());
    }

    @Test
    void validateFirstFieldOfOneDeclarationIsDocumented(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Multi.java",
                "package com.example;\n" + "public class Multi {\n" + "    /** Shared doc. */\n"
                        + "    public int a, b;\n" + "}\n");

        assertEquals("Shared doc.", result.getJavaDoc("com.example.Multi#a").getComment());
        assertNotNull(result.getJavaDoc("com.example.Multi#b"));
    }

    @Test
    void validateUnrelatedCompileErrorDoesNotHideResolvableConstant(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Consts.java",
                "package com.example;\n" + "public class Consts {\n"
                        + "    public static final String NAME = \"ConstXmlType\";\n" + "}\n",
                "Neighbour.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = Consts.NAME) @org.unknown.Missing\n"
                        + "public class Neighbour extends org.unknown.Base {\n" + "    int broken = \"text\";\n"
                        + "}\n");

        final ClassLocation loc = result.getLocation("com.example.ConstXmlType");
        assertNotNull(loc, "Unexpected paths " + result.getPaths());
        assertEquals("ConstXmlType", loc.getAnnotationRenamedTo());
    }

    //
    // Private helpers
    //

    /**
     * Writes each (file name, source) pair into the temp directory and runs a JavaDocExtractor over them.
     */
    SearchableDocumentation extract(final File tempDir, final String... nameAndSource) throws Exception {
        final List<File> files = new ArrayList<>();
        for (int i = 0; i < nameAndSource.length; i += 2) {
            final File file = new File(tempDir, nameAndSource[i]);
            Files.createDirectories(file.toPath().getParent());
            Files.write(file.toPath(), nameAndSource[i + 1].getBytes(StandardCharsets.UTF_8));
            files.add(file);
        }
        final JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.setEncoding("UTF-8");
        extractor.addSourceFiles(files);
        return extractor.process();
    }

    /**
     * Simple helper class wrapping the path2LocationMap and the sortableLocations2JavaDocDataMap.
     */
    class MapWrapper {

        SortedMap<String, SortableLocation> path2LocationMap;
        SortedMap<SortableLocation, JavaDocData> sortableLocations2JavaDocDataMap;

        /**
         * Creates a MapWrapper using the data retrieved from a SearchableDocumentation
         *
         * @param searchableDocumentation A non-null SearchableDocumentation instance.
         */
        public MapWrapper(final SearchableDocumentation searchableDocumentation) {

            // Check sanity
            Validate.notNull(searchableDocumentation, "searchableDocumentation");

            // Assign state
            this.sortableLocations2JavaDocDataMap = searchableDocumentation.getAll();
            this.path2LocationMap = new TreeMap<>();

            for (Map.Entry<SortableLocation, JavaDocData> current : sortableLocations2JavaDocDataMap.entrySet()) {
                path2LocationMap.put(current.getKey().getPath(), current.getKey());
            }
        }

        /**
         * Validates that the JavaDoc found at the supplied SortableLocation path equals the expected value.
         *
         * @param expected The expected JavaDoc comment text.
         * @param path     The SortableLocation path where the text was expected.
         * @see SortableLocation#getPath()
         */
        public void validateJavaDocCommentText(final String expected, final String path) {

            final SortableLocation sortableLocation = path2LocationMap.get(path);
            final JavaDocData xmlWrapperJavaDocData = sortableLocations2JavaDocDataMap.get(sortableLocation);

            // All Done.
            assertEquals(expected, xmlWrapperJavaDocData.getComment());
        }
    }

    private void validateJavaDocCommentText(final MapWrapper wrapper, final String expected, final String path) {

        final SortableLocation sortableLocation = wrapper.path2LocationMap.get(path);
        final JavaDocData xmlWrapperJavaDocData = wrapper.sortableLocations2JavaDocDataMap.get(sortableLocation);

        // All Done.
        assertEquals(expected, xmlWrapperJavaDocData.getComment());
    }

    private SearchableDocumentation getSearchableDocumentationFor(
            final JavacJavaDocExtractor unitUnderTest,
            final int expectedNumberOfFiles,
            final File... sourceFileDirectories) {

        // Ensure that the encoding is correctly set
        unitUnderTest.setEncoding("UTF-8");

        // Convert the supplied directory Files to a List
        final List<Path> sourceDirs = new ArrayList<>();
        for (File current : sourceFileDirectories) {
            sourceDirs.add(current.toPath());
        }

        // Exclude any ".xsd" files found within the source directory files given
        final List<Filter<File>> excludeFilesMatching = new ArrayList<>();
        excludeFilesMatching.add(new PatternFileFilter(List.of("\\.xsd")));
        Filters.initialize(log, excludeFilesMatching);

        // Find all normal Files not being ".xsd" files below the supplied sourceDirs
        final List<File> sourceFiles =
                toFiles(FileSystemUtilities.resolveRecursively(sourceDirs, excludeFilesMatching, log));
        assertEquals(expectedNumberOfFiles, sourceFiles.size());

        // Add the found files as source files
        unitUnderTest.addSourceFiles(sourceFiles);

        // Launch the JavaDocExtractor and find
        // the resulting SearchableDocumentation.
        return unitUnderTest.process();
    }

    // ========================================================================================
    // Tests for JDK 23 Markdown /// documentation comment support (issue #404)
    // ========================================================================================

    /**
     * Verifies that a single-line Markdown /// comment is converted to a one-line Javadoc block.
     *
     * <p>Input:  {@code "    /// Controls whether the feature is enabled."}</p>
     * <p>Expected output is a {@code /** ... *&#47;} block with the same content.</p>
     */
    @Test
    void convertMarkdownComments_singleLine() {

        // Assemble: a class with a single /// line above a field
        final String source = "public class Foo {\n"
                + "    /// Controls whether the feature is enabled.\n"
                + "    private boolean enabled;\n"
                + "}\n";

        // Act
        final String converted = MarkdownComments.toJavadoc(source);

        // Assert: the /// line must become a proper /** ... */ block
        assertTrue(converted.contains("/**"), "Expected opening Javadoc delimiter '/**'");
        assertTrue(
                converted.contains("* Controls whether the feature is enabled."),
                "Expected comment body line with ' * <content>'");
        assertTrue(converted.contains("*/"), "Expected closing Javadoc delimiter '*/'");
        // The /// marker itself must not appear in the output
        assertFalse(converted.contains("///"), "Unexpected '///' in converted output");
    }

    @Test
    void validateMarkdownCommentsReadTheSameFromCrlfAndLfSources(@TempDir File tempDir) throws Exception {
        final String lf = "package com.example;\n" + "/// First line.\n" + "///\n" + "/// Second line.\n"
                + "public class CrlfBean {\n" + "    /// The field.\n" + "    /// More about it.\n"
                + "    public String field;\n" + "}\n";

        final File lfDir = new File(tempDir, "lf");
        final File crlfDir = new File(tempDir, "crlf");
        assertTrue(lfDir.mkdirs() && crlfDir.mkdirs());
        final SearchableDocumentation fromLf = extract(lfDir, "CrlfBean.java", lf);
        final SearchableDocumentation fromCrlf = extract(crlfDir, "CrlfBean.java", lf.replace("\n", "\r\n"));

        for (String path : fromLf.getPaths()) {
            assertEquals(
                    fromLf.getJavaDoc(path).getComment(),
                    fromCrlf.getJavaDoc(path).getComment(),
                    "Comment of " + path);
        }
        assertEquals(
                "First line.\n\nSecond line.",
                fromCrlf.getJavaDoc("com.example.CrlfBean").getComment());
    }

    /**
     * Verifies that multi-line consecutive Markdown /// comments are merged into a single Javadoc block.
     *
     * <p>JEP 467 specifies that consecutive {@code ///} lines form one documentation comment,
     * analogous to how consecutive lines inside a {@code /** ... *&#47;} block form one comment.</p>
     */
    @Test
    void convertMarkdownComments_multiLine() {

        // Assemble: three consecutive /// lines
        final String source = "public class Foo {\n"
                + "    /// First line.\n"
                + "    ///\n"
                + "    /// Third line after blank.\n"
                + "    private int count;\n"
                + "}\n";

        // Act
        final String converted = MarkdownComments.toJavadoc(source);

        // Assert: all three lines are inside one /** ... */ block
        assertTrue(converted.contains("/**"), "Expected opening Javadoc delimiter '/**'");
        assertTrue(converted.contains("* First line."), "Expected first content line");
        // The blank /// becomes a blank body line " * "
        assertTrue(converted.contains("* Third line after blank."), "Expected third content line");
        assertTrue(converted.contains("*/"), "Expected closing Javadoc delimiter '*/'");
        assertFalse(converted.contains("///"), "Unexpected '///' in converted output");
        // Verify only one Javadoc opening — three /// lines produce a single /** block
        assertEquals(
                1,
                countOccurrences(converted, "/**"),
                "Three consecutive /// lines should produce exactly one /** block");
    }

    /**
     * Verifies that two separate groups of /// lines each produce their own Javadoc block.
     *
     * <p>When /// comment runs are separated by non-/// lines they form independent doc comments,
     * just as separate {@code /** ... *&#47;} blocks do in traditional Javadoc.</p>
     */
    @Test
    void convertMarkdownComments_separateGroups() {

        // Assemble: two independent comment groups separated by a field declaration
        final String source = "public class Foo {\n"
                + "    /// First field comment.\n"
                + "    private boolean enabled;\n"
                + "\n"
                + "    /// Second field comment.\n"
                + "    private String name;\n"
                + "}\n";

        // Act
        final String converted = MarkdownComments.toJavadoc(source);

        // Assert: two separate /** ... */ blocks
        assertEquals(
                2,
                countOccurrences(converted, "/**"),
                "Two separate /// groups should each become their own /** block");
        assertTrue(converted.contains("* First field comment."), "Expected first comment body");
        assertTrue(converted.contains("* Second field comment."), "Expected second comment body");
        assertFalse(converted.contains("///"), "Unexpected '///' in converted output");
    }

    /**
     * Verifies that files without any /// comment lines are returned unmodified.
     *
     * <p>This is a fast path — the implementation short-circuits on {@code !source.contains("///")}
     * so files using only traditional Javadoc are never passed through the conversion logic.</p>
     */
    @Test
    void convertMarkdownComments_noMarkdownLines_returnsUnchanged() {

        // Assemble: a file with only traditional Javadoc
        final String source = "/**\n" + " * Traditional Javadoc.\n" + " */\n" + "public class Foo {}\n";

        // Act
        final String converted = MarkdownComments.toJavadoc(source);

        // Assert: source is returned unchanged when no /// markers are present
        assertEquals(source, converted, "Source without /// lines must be returned unchanged");
    }

    /**
     * Integration test: verifies that {@link JavaDocExtractor} correctly extracts documentation
     * from a Java source file that uses JDK 23 Markdown {@code ///} documentation comments.
     *
     * <p>The test data file {@code MarkdownDocBean.java} in the {@code markdown} test resource
     * directory uses {@code ///} comments on the class and three fields. After processing, the
     * extractor must expose JavaDocData for each documented element.</p>
     */
    @Test
    void extractJavaDocFromMarkdownComments() {

        // Assemble
        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log);
        unitUnderTest.setEncoding("UTF-8");

        final List<Path> sourceDirs = List.of(javaDocMarkdownDir.toPath());
        final List<File> sourceFiles = toFiles(FileSystemUtilities.resolveRecursively(sourceDirs, null, log));

        // Act
        unitUnderTest.addSourceFiles(sourceFiles);
        final SearchableDocumentation result = unitUnderTest.process();

        // Assert: the class-level comment must be captured
        final SortedMap<SortableLocation, JavaDocData> allDocs = result.getAll();
        assertFalse(allDocs.isEmpty(), "Expected at least one documented element");

        // Find class-level documentation for markdown.MarkdownDocBean
        boolean foundClassDoc = false;
        boolean foundEnabledFieldDoc = false;
        boolean foundNameFieldDoc = false;
        boolean foundMaxRetriesFieldDoc = false;

        for (Map.Entry<SortableLocation, JavaDocData> entry : allDocs.entrySet()) {
            final String text = entry.getValue().getComment();
            if (text == null) {
                continue;
            }
            if (text.contains("A simple configuration bean")) {
                foundClassDoc = true;
            }
            if (text.contains("Controls whether the feature is enabled")) {
                foundEnabledFieldDoc = true;
            }
            if (text.contains("The display name shown to the user")) {
                foundNameFieldDoc = true;
            }
            if (text.contains("The maximum retry count")) {
                foundMaxRetriesFieldDoc = true;
            }
        }

        assertTrue(foundClassDoc, "Expected class-level Markdown /// comment to be extracted as JavaDoc");
        assertTrue(foundEnabledFieldDoc, "Expected 'enabled' field Markdown /// comment to be extracted as JavaDoc");
        assertTrue(foundNameFieldDoc, "Expected 'name' field Markdown /// comment to be extracted as JavaDoc");
        assertTrue(
                foundMaxRetriesFieldDoc, "Expected 'maxRetries' field Markdown /// comment to be extracted as JavaDoc");
    }

    /**
     * Counts the number of non-overlapping occurrences of {@code needle} in {@code haystack}.
     *
     * @param haystack the string to search in
     * @param needle   the substring to count
     * @return the number of occurrences
     */
    private static int countOccurrences(final String haystack, final String needle) {
        int count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) != -1) {
            count++;
            index += needle.length();
        }
        return count;
    }

    @Test
    void validateNestedClassDoesNotOverwriteTopLevelClassOfTheSameName(@TempDir File tempDir) throws Exception {

        // Assemble: two nested Builders in one package, and a nested Line read after a top-level Line.
        final File order = writeSource(
                tempDir,
                "Order",
                "package com.example;\n"
                        + "public class Order {\n"
                        + "    /** Order builder. */\n"
                        + "    public static class Builder {}\n"
                        + "    /** Nested line. */\n"
                        + "    public static class Line {\n"
                        + "        /** Nested quantity. */\n"
                        + "        private int quantity;\n"
                        + "    }\n"
                        + "}\n");
        final File invoice = writeSource(
                tempDir,
                "Invoice",
                "package com.example;\n"
                        + "public class Invoice {\n"
                        + "    /** Invoice builder. */\n"
                        + "    public static class Builder {}\n"
                        + "}\n");
        final File line = writeSource(
                tempDir,
                "Line",
                "package com.example;\n"
                        + "/** Top-level line. */\n"
                        + "public class Line {\n"
                        + "    /** Top-level quantity. */\n"
                        + "    private int quantity;\n"
                        + "}\n");

        // Act
        final JavacJavaDocExtractor extractor = TestJavaDocExtractors.create(log);
        extractor.addSourceFiles(List.of(line, order, invoice));
        final SearchableDocumentation result = extractor.process();

        // Assert: the nested Line does not overwrite the JavaDoc of the top-level Line.
        assertEquals("Top-level line.", result.getJavaDoc("com.example.Line").getComment());
        assertEquals(
                "Top-level quantity.",
                result.getJavaDoc("com.example.Line#quantity").getComment());
        assertNotNull(result.getJavaDoc("com.example.Builder"));
    }

    @Test
    void validateNestedClassesResolveConstantsOfEnclosingClasses(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Outer.java",
                "package com.example;\n"
                        + "import jakarta.xml.bind.annotation.XmlElement;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "public class Outer {\n"
                        + "    static final String INNER_NAME = \"InnerXmlType\";\n"
                        + "    static final String DEEP_NAME = \"DeepXmlType\";\n"
                        + "    static final String PREFIX = \"Prefixed\";\n"
                        + "    @XmlType(name = INNER_NAME)\n"
                        + "    public static class Inner {\n"
                        + "        /** Inner field. */\n"
                        + "        @XmlElement(name = PREFIX + \"Field\")\n"
                        + "        private String field;\n"
                        + "    }\n"
                        + "    public static class Middle {\n"
                        + "        static final String MIDDLE_NAME = \"MiddleXmlType\";\n"
                        + "        @XmlType(name = DEEP_NAME)\n"
                        + "        public static class Deep {}\n"
                        + "        @XmlType(name = Middle.MIDDLE_NAME)\n"
                        + "        public static class Qualified {}\n"
                        + "        @XmlType(name = Sibling.SIBLING_NAME)\n"
                        + "        public static class Neighbour {}\n"
                        + "        public static class Sibling {\n"
                        + "            static final String SIBLING_NAME = \"SiblingXmlType\";\n"
                        + "        }\n"
                        + "    }\n"
                        + "}\n");

        // An unqualified name, declared one or two enclosing classes out.
        assertRenamedTo(result, "InnerXmlType");
        assertRenamedTo(result, "DeepXmlType");

        // A name qualified by an enclosing nested class, or by a nested class beside it.
        assertRenamedTo(result, "MiddleXmlType");
        assertRenamedTo(result, "SiblingXmlType");

        // A concatenation in a member annotation of a nested class.
        final JavaDocData fieldDoc = result.getJavaDoc("com.example.InnerXmlType#PrefixedField");
        assertNotNull(fieldDoc, "Expected com.example.InnerXmlType#PrefixedField in " + result.getPaths());
        assertEquals("Inner field.", fieldDoc.getComment());
    }

    /**
     * Sources javac cannot read do not fail the extraction; the valid sources still give
     * their JavaDoc, and the log tells about the error.
     */
    @Test
    void validateSyntaxErrorInOneSourceIsWarnedAboutAndTheOthersAreExtracted(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Valid.java",
                "package com.example;\n" + "/** Valid class. */\n" + "public class Valid {}\n",
                "Broken.java",
                "package com.example;\n" + "public class Broken {\n" + "    int x = ;\n" + "}\n");

        assertEquals("Valid class.", result.getJavaDoc("com.example.Valid").getComment());

        final String warning = log.getLogBuffer().keySet().stream().collect(Collectors.joining("\n"));
        assertTrue(warning.contains("(WARN)") && warning.contains("Broken.java:3"), "Log was: " + warning);
    }

    /**
     * The declaration's comment goes to both fields {@code a} and {@code b} declared together, as the javadoc tool does.
     */
    @Test
    void validateEveryFieldOfOneDeclarationIsDocumented(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "Multi.java",
                "package com.example;\n" + "public class Multi {\n" + "    /** Shared doc. */\n"
                        + "    public int a, b;\n" + "}\n");

        assertEquals("Shared doc.", result.getJavaDoc("com.example.Multi#a").getComment());
        assertEquals("Shared doc.", result.getJavaDoc("com.example.Multi#b").getComment());
    }

    /**
     * A constant of another class's nested class (issue #513), reached through a single-type import, the same package
     * and a type wildcard import, in a type name and in an element name.
     */
    @Test
    void validateConstantOfNestedClassOfOtherClass(@TempDir File tempDir) throws Exception {
        assertNestedConstantOfOtherClass(new File(tempDir, "single"), "com.other", "import com.other.OtherNames;\n");
        assertNestedConstantOfOtherClass(new File(tempDir, "same"), "com.example", "");
        assertNestedConstantOfOtherClass(new File(tempDir, "wildcard"), "com.other", "import com.other.*;\n");
    }

    private void assertNestedConstantOfOtherClass(
            final File directory, final String otherPackage, final String otherImport) throws Exception {

        final SearchableDocumentation result = extract(
                directory,
                "OtherNames.java",
                "package " + otherPackage + ";\n" + "public class OtherNames {\n"
                        + "    public static class Inner {\n"
                        + "        public static final String IMPORTED = \"InnerXmlType\";\n"
                        + "        public static final String ELEMENT = \"innerElement\";\n" + "    }\n" + "}\n",
                "NestedUser.java",
                "package com.example;\n" + otherImport + "import jakarta.xml.bind.annotation.XmlElement;\n"
                        + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "@XmlType(name = OtherNames.Inner.IMPORTED)\n" + "public class NestedUser {\n"
                        + "    /** Field doc. */\n" + "    @XmlElement(name = OtherNames.Inner.ELEMENT)\n"
                        + "    private String field;\n" + "}\n");

        assertRenamedTo(result, "InnerXmlType");
        final JavaDocData fieldDoc = result.getJavaDoc("com.example.InnerXmlType#innerElement");
        assertNotNull(fieldDoc, "Expected com.example.InnerXmlType#innerElement in " + result.getPaths());
        assertEquals("Field doc.", fieldDoc.getComment());
    }

    /**
     * A constant inherited from a superclass or an interface resolves by its simple name and through the subclass.
     */
    @Test
    void validateInheritedConstants(@TempDir File tempDir) throws Exception {
        final SearchableDocumentation result = extract(
                tempDir,
                "com/example/BaseNames.java",
                "package com.example;\n" + "public class BaseNames {\n"
                        + "    public static final String FROM_SUPER = \"SuperXmlType\";\n" + "}\n",
                "com/example/IfaceNames.java",
                "package com.example;\n" + "public interface IfaceNames {\n"
                        + "    String FROM_IFACE = \"IfaceXmlType\";\n" + "}\n",
                "com/example/SuperUser.java",
                "package com.example;\n" + "import jakarta.xml.bind.annotation.XmlType;\n"
                        + "public class SuperUser extends BaseNames implements IfaceNames {\n"
                        + "    @XmlType(name = FROM_SUPER)\n" + "    public static class A {}\n"
                        + "    @XmlType(name = SuperUser.FROM_IFACE)\n" + "    public static class B {}\n" + "}\n");

        assertRenamedTo(result, "SuperXmlType");
        assertRenamedTo(result, "IfaceXmlType");
    }

    private static void assertRenamedTo(final SearchableDocumentation result, final String xmlTypeName) {
        final ClassLocation loc = result.getLocation("com.example." + xmlTypeName);
        assertNotNull(loc, "Expected a location for com.example." + xmlTypeName + " in " + result.getPaths());
        assertEquals(xmlTypeName, loc.getAnnotationRenamedTo());
    }

    private static File writeSource(final File directory, final String className, final String source)
            throws IOException {
        final File toReturn = new File(directory, className + ".java");
        Files.write(toReturn.toPath(), source.getBytes(StandardCharsets.UTF_8));
        return toReturn;
    }

    private static List<File> toFiles(final List<Path> paths) {
        final List<File> toReturn = new ArrayList<>();
        for (Path current : paths) {
            toReturn.add(current.toFile());
        }
        return toReturn;
    }
}
