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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Stream;

import org.apache.maven.plugin.logging.Log;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Runs the {@link JavaDocExtractorGoldenTest} tests against the {@link JavacJavaDocExtractor}.
 */
class JavacJavaDocExtractorGoldenTest extends JavaDocExtractorGoldenTest {

    private boolean withoutClasspath;

    @Override
    ExtractorUnderTest newExtractor(final Log log) {
        if (withoutClasspath) {
            try {
                return ExtractorUnderTest.javac(
                        log,
                        List.of(Files.createTempDirectory("empty-classpath").toFile()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return ExtractorUnderTest.javac(log);
    }

    /**
     * Without the JAXB API on the classpath javac cannot resolve the annotations, so the extractor identifies them by
     * their imports, and must still find the same names as with the classpath.
     */
    @TestFactory
    Stream<DynamicTest> extractedJavaDocMatchesGoldenFileWithoutJaxbOnTheClasspath() {
        withoutClasspath = true;
        return Stream.of(FIXTURES)
                .map(fixture -> DynamicTest.dynamicTest(fixture, () -> assertMatchesGoldenFile(fixture)));
    }
}
