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
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.plugin.logging.Log;

/**
 * Creates {@link JavacJavaDocExtractor}s that resolve the sources against the classpath of the test JVM.
 */
public final class TestJavaDocExtractors {

    private TestJavaDocExtractors() {}

    /**
     * Creates an extractor that resolves the sources against the classpath of the test JVM.
     */
    public static JavacJavaDocExtractor create(final Log log) {
        return create(log, testClasspath());
    }

    /**
     * Creates an extractor that resolves the sources against the given classpath.
     */
    public static JavacJavaDocExtractor create(final Log log, final List<File> classpath) {
        final JavacJavaDocExtractor extractor = new JavacJavaDocExtractor(log);
        extractor.setClasspath(classpath);
        return extractor;
    }

    static List<File> testClasspath() {
        final List<File> classpath = new ArrayList<>();
        for (String current : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classpath.add(new File(current));
        }
        return classpath;
    }
}
