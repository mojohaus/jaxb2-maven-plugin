package org.codehaus.mojo.jaxb2.schemageneration;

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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractXsdGeneratorMojoSourceTypesTest {

    @TempDir
    Path dir;

    private Path write(final String name, final String content) throws IOException {
        final Path file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void normalClassGetsQualifiedName() throws IOException {
        final Path file = write("Foo.java", "package se.west.gnat;\npublic class Foo { static class Inner {} }\n");

        assertEquals(List.of("se.west.gnat.Foo"), AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
    }

    @Test
    void allTopLevelTypeKindsAreFound() throws IOException {
        final Path file = write(
                "Two.java",
                "package a.b;\n" + "public class Two {}\n"
                        + "interface Other {}\n"
                        + "enum Color { RED }\n"
                        + "@interface Marker {}\n");

        assertEquals(
                List.of("a.b.Two", "a.b.Other", "a.b.Color", "a.b.Marker"),
                AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
    }

    @Test
    void defaultPackageHasNoPrefix() throws IOException {
        final Path file = write("Bare.java", "public class Bare {}\n");

        assertEquals(List.of("Bare"), AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
        assertNull(AbstractXsdGeneratorMojo.readPackageName(file, "UTF-8"));
    }

    @Test
    void packageInfoYieldsPackageName() throws IOException {
        final Path file = write("package-info.java", "@Deprecated\npackage se.west.gnat;\n");

        assertEquals("se.west.gnat", AbstractXsdGeneratorMojo.readPackageName(file, "UTF-8"));
        assertEquals(List.of(), AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
    }

    @Test
    void encodingIsHonoured() throws IOException {
        final Path file = dir.resolve("Latin.java");
        Files.write(file, "package p;\n// caf\u00e9\npublic class Latin {}\n".getBytes(StandardCharsets.ISO_8859_1));

        assertEquals(List.of("p.Latin"), AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "ISO-8859-1"));
        assertThrows(IOException.class, () -> AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
    }

    @Test
    void syntaxErrorIsReported() throws IOException {
        final Path file = write("Broken.java", "package p;\npublic class Broken {\n");

        assertThrows(IOException.class, () -> AbstractXsdGeneratorMojo.readTopLevelTypeNames(file, "UTF-8"));
    }

    @Test
    void readsTypesWithThePlatformEncodingWhenNoneIsGiven(@TempDir Path tempDir) throws IOException {
        final Path source = tempDir.resolve("Plain.java");
        Files.write(source, "package com.example;\npublic class Plain {}\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(Arrays.asList("com.example.Plain"), AbstractXsdGeneratorMojo.readTopLevelTypeNames(source, null));
    }

    @Test
    void rejectsAnUnknownEncodingWithAnIOException(@TempDir Path tempDir) throws IOException {
        final Path source = tempDir.resolve("Plain.java");
        Files.write(source, "package com.example;\npublic class Plain {}\n".getBytes(StandardCharsets.US_ASCII));

        final IOException e = assertThrows(
                IOException.class, () -> AbstractXsdGeneratorMojo.readTopLevelTypeNames(source, "no-such-encoding"));
        assertTrue(e.getMessage().contains("Plain.java"), e.getMessage());
    }
}
