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
import java.util.List;

import org.apache.maven.plugin.logging.Log;

/**
 * Extracts Javadoc using the JDK compiler under the original extractor name.
 * The fluent methods retain their original return type for callers compiled against 4.3.1.
 */
public class JavaDocExtractor extends JavacJavaDocExtractor {
    public JavaDocExtractor(final Log log) {
        super(log);
    }

    @Override
    public JavaDocExtractor addSourceFiles(final List<File> sourceCodeFiles) {
        super.addSourceFiles(sourceCodeFiles);
        return this;
    }

    @Override
    public JavaDocExtractor addSourceURLs(final List<URL> sourceCodeURLs) {
        super.addSourceURLs(sourceCodeURLs);
        return this;
    }
}
