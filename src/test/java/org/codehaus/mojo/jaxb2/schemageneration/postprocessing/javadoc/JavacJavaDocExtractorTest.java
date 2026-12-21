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

import org.apache.maven.plugin.logging.Log;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.location.ClassLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Runs the {@link JavaDocExtractorTest} tests against the {@link JavacJavaDocExtractor}.
 */
class JavacJavaDocExtractorTest extends JavaDocExtractorTest {

    @Override
    ExtractorUnderTest newExtractor(final Log log) {
        return ExtractorUnderTest.javac(log);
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
        assertEquals(true, qualifiedDir.mkdirs());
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
}
