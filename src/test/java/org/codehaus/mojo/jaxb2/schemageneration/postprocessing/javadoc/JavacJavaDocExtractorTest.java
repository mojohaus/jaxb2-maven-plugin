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
import java.util.stream.Collectors;

import org.apache.maven.plugin.logging.Log;
import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.ClassLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the {@link JavaDocExtractorTest} tests against the {@link JavacJavaDocExtractor}.
 */
class JavacJavaDocExtractorTest extends JavaDocExtractorTest {

    private Log capturedLog;

    @Override
    ExtractorUnderTest newExtractor(final Log log) {
        capturedLog = log;
        return ExtractorUnderTest.javac(log);
    }

    /**
     * Sources javac cannot read do not fail the extraction, which QDox tolerated too; the valid sources still give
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

        final String warning =
                ((BufferingLog) capturedLog).getLogBuffer().keySet().stream().collect(Collectors.joining("\n"));
        assertTrue(warning.contains("(WARN)") && warning.contains("Broken.java:3"), "Log was: " + warning);
    }

    /**
     * An annotation on a class is not in the scope of the members of that class, so javac cannot resolve
     * {@code Holder} here, and the source does not compile. QDox looked it up in the class anyway; the javac based
     * extractor keeps the expression as written, and resolves the name once it is qualified by the enclosing class.
     */
    @Override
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

    /**
     * QDox documents only the first of the fields {@code a} and {@code b} declared together, and leaves the other
     * without a comment; javac gives the declaration's comment to both, as the javadoc tool does.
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
}
