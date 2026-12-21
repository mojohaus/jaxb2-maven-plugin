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
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.maven.plugin.logging.Log;

/**
 * The methods the JavaDoc extractor tests use, so that one set of tests runs against both the QDox based
 * {@link JavaDocExtractor} and the {@link JavacJavaDocExtractor}.
 */
interface ExtractorUnderTest {

    void setEncoding(String encoding);

    void addSourceFiles(List<File> sourceCodeFiles);

    void addSourceURLs(List<URL> sourceCodeURLs);

    SearchableDocumentation process();

    /**
     * Wraps a {@link JavaDocExtractor}.
     */
    static ExtractorUnderTest qdox(final Log log) {

        final JavaDocExtractor extractor = new JavaDocExtractor(log);
        return new ExtractorUnderTest() {
            @Override
            public void setEncoding(final String encoding) {
                extractor.setEncoding(encoding);
            }

            @Override
            public void addSourceFiles(final List<File> sourceCodeFiles) {
                extractor.addSourceFiles(sourceCodeFiles);
            }

            @Override
            public void addSourceURLs(final List<URL> sourceCodeURLs) {
                extractor.addSourceURLs(sourceCodeURLs);
            }

            @Override
            public SearchableDocumentation process() {
                return extractor.process();
            }
        };
    }

    /**
     * Wraps a {@link JavacJavaDocExtractor} that resolves the sources against the classpath of the test JVM.
     */
    static ExtractorUnderTest javac(final Log log) {

        final List<File> classpath = new ArrayList<>();
        for (String current :
                Arrays.asList(System.getProperty("java.class.path").split(File.pathSeparator))) {
            classpath.add(new File(current));
        }
        return javac(log, classpath);
    }

    /**
     * Wraps a {@link JavacJavaDocExtractor} that resolves the sources against the given classpath.
     */
    static ExtractorUnderTest javac(final Log log, final List<File> classpath) {

        final JavacJavaDocExtractor extractor = new JavacJavaDocExtractor(log);
        extractor.setClasspath(classpath);

        return new ExtractorUnderTest() {
            @Override
            public void setEncoding(final String encoding) {
                extractor.setEncoding(encoding);
            }

            @Override
            public void addSourceFiles(final List<File> sourceCodeFiles) {
                extractor.addSourceFiles(sourceCodeFiles);
            }

            @Override
            public void addSourceURLs(final List<URL> sourceCodeURLs) {
                extractor.addSourceURLs(sourceCodeURLs);
            }

            @Override
            public SearchableDocumentation process() {
                return extractor.process();
            }
        };
    }
}
