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
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.shared.FileSystemUtilities;
import org.codehaus.mojo.jaxb2.shared.filters.Filter;
import org.codehaus.mojo.jaxb2.shared.filters.Filters;
import org.codehaus.mojo.jaxb2.shared.filters.pattern.PatternFileFilter;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Records the exact output of the {@link JavacJavaDocExtractor} for each javadoc fixture directory as golden files, so that
 * a change of the extracted comments and tags shows up as a diff.
 *
 * <p>To regenerate the golden files after an intended change, run the test with
 * {@code -Djaxb2.golden.update=true} and review the diff.</p>
 */
class JavacJavaDocExtractorGoldenTest {

    static final String[] FIXTURES = {"basic", "annotated", "enums", "xmlwrappers", "markdown", "methodbased"};

    private static final String FIXTURE_ROOT = "testdata/schemageneration/javadoc";
    private static final String UPDATE_PROPERTY = "jaxb2.golden.update";

    @TestFactory
    Stream<DynamicTest> extractedJavaDocMatchesGoldenFile() {
        return Stream.of(FIXTURES)
                .map(fixture -> DynamicTest.dynamicTest(
                        fixture, () -> assertMatchesGoldenFile(fixture, TestJavaDocExtractors.testClasspath())));
    }

    /**
     * Without the JAXB API on the classpath javac cannot resolve the annotations, so the extractor identifies them by
     * their imports, and must still find the same names as with the classpath.
     */
    @TestFactory
    Stream<DynamicTest> extractedJavaDocMatchesGoldenFileWithoutJaxbOnTheClasspath(@TempDir final Path emptyDir) {
        return Stream.of(FIXTURES)
                .map(fixture -> DynamicTest.dynamicTest(
                        fixture, () -> assertMatchesGoldenFile(fixture, List.of(emptyDir.toFile()))));
    }

    void assertMatchesGoldenFile(final String fixture, final List<File> classpath) throws Exception {

        // Assemble
        final BufferingLog log = new BufferingLog(BufferingLog.LogLevel.DEBUG);
        final Path fixtureDir = resourcePath(FIXTURE_ROOT + "/" + fixture);
        assertTrue(Files.isDirectory(fixtureDir), "Missing fixture directory " + fixtureDir);

        final List<Filter<File>> excludeXsd = new ArrayList<>();
        excludeXsd.add(new PatternFileFilter(List.of("\\.xsd")));
        Filters.initialize(log, excludeXsd);

        final List<File> sourceFiles = new ArrayList<>();
        for (Path current : FileSystemUtilities.resolveRecursively(List.of(fixtureDir), excludeXsd, log)) {
            sourceFiles.add(current.toFile());
        }
        assertTrue(!sourceFiles.isEmpty(), "No source files found in " + fixtureDir);

        final JavacJavaDocExtractor unitUnderTest = TestJavaDocExtractors.create(log, classpath);
        unitUnderTest.setEncoding("UTF-8");
        unitUnderTest.addSourceFiles(sourceFiles);

        // Act
        final String actual = render(unitUnderTest.process());

        // Assert
        final Path goldenFile = goldenFileFor(fixture);
        if (Boolean.getBoolean(UPDATE_PROPERTY)) {
            Files.createDirectories(goldenFile.getParent());
            Files.writeString(goldenFile, actual, StandardCharsets.UTF_8);
        }
        assertTrue(Files.isRegularFile(goldenFile), "Missing golden file " + goldenFile);
        // A Windows checkout may turn the golden file's line endings into CRLF; the rendering always uses LF.
        final String expected =
                Files.readString(goldenFile, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertEquals(expected, actual, "Golden file " + goldenFile);
    }

    /**
     * Renders every path in sorted order with its location type, renamed-to value, comment and tags. Values are quoted
     * and escaped so that any whitespace difference shows up.
     */
    private static String render(final SearchableDocumentation documentation) {

        final StringBuilder out = new StringBuilder();
        for (String path : documentation.getPaths()) {
            final SortableLocation location = documentation.getLocation(path);
            final JavaDocData data = documentation.getJavaDoc(path);

            out.append("path: ").append(quote(path)).append('\n');
            out.append("  location: ")
                    .append(location.getClass().getSimpleName())
                    .append('\n');
            out.append("  renamedTo: ")
                    .append(quote(location.getAnnotationRenamedTo()))
                    .append('\n');
            out.append("  comment: ").append(quote(data.getComment())).append('\n');
            for (Map.Entry<String, String> tag : data.getTag2ValueMap().entrySet()) {
                out.append("  tag ")
                        .append(quote(tag.getKey()))
                        .append(": ")
                        .append(quote(tag.getValue()))
                        .append('\n');
            }
        }
        return out.toString();
    }

    private static String quote(final String value) {

        if (value == null) {
            return "<null>";
        }
        final StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20 || c > 0x7e) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }

    private static Path resourcePath(final String name) throws URISyntaxException {
        return Paths.get(JavacJavaDocExtractorGoldenTest.class
                .getClassLoader()
                .getResource(name)
                .toURI());
    }

    /**
     * The golden file lives in the source tree when updating, otherwise on the test classpath.
     */
    private static Path goldenFileFor(final String fixture) throws URISyntaxException, IOException {

        final String relative = FIXTURE_ROOT + "/golden/" + fixture + ".txt";
        if (Boolean.getBoolean(UPDATE_PROPERTY)) {
            return Paths.get("src/test/resources", relative);
        }
        return resourcePath(relative);
    }
}
