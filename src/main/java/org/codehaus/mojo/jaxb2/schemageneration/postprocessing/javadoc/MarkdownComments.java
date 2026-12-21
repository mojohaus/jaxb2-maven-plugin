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

import java.util.ArrayList;
import java.util.List;

/**
 * Converts JDK 23+ Markdown documentation comments to standard Javadoc, for the extractors whose source readers
 * do not read them.
 */
final class MarkdownComments {

    private MarkdownComments() {}

    /**
     * Converts JDK 23+ Markdown documentation comments ({@code ///}) to standard Javadoc
     * ({@code /** ... *&#47;}) format so that the compiler can parse them.
     *
     * <p>JEP 467 defines Markdown documentation comments as consecutive lines where each line
     * begins with optional whitespace followed by {@code ///}. A group of consecutive {@code ///}
     * lines is treated as a single documentation comment. Blank {@code ///} lines (i.e., just
     * {@code ///} with no following content) produce an empty comment line, analogous to an empty
     * line in traditional Javadoc.</p>
     *
     * <p>Algorithm:</p>
     * <ol>
     *   <li>Scan each line to detect runs of consecutive {@code ///} lines.</li>
     *   <li>Replace the leading {@code ///} on the first line with {@code /**} and strip the {@code ///}
     *       prefix from subsequent lines (replacing it with {@code  *}), then close the block with
     *       {@code  *&#47;} after the last {@code ///} line in the run.</li>
     *   <li>Non-{@code ///} lines pass through unchanged.</li>
     * </ol>
     *
     * @param source The Java source code text to transform. Must not be null.
     * @return The transformed source text with all {@code ///} comment runs replaced by Javadoc blocks.
     */
    static String toJavadoc(final String source) {

        // Split preserving original line endings so the reconstructed source compiles cleanly.
        final String[] lines = source.split("\n", -1);
        final List<String> result = new ArrayList<>(lines.length + 16);

        // Accumulate a run of consecutive /// lines; flush to a /** ... */ block when the run ends.
        final List<String> markdownRun = new ArrayList<>();

        for (final String line : lines) {

            // Detect a Markdown documentation comment line: optional whitespace then "///".
            // We use trimmed detection but preserve the leading whitespace for the converted output.
            final String trimmed = line.stripLeading();
            if (trimmed.startsWith("///")) {

                // Record the leading indentation of the first line in this run; all subsequent
                // lines in the run use the same indent to produce well-aligned Javadoc.
                final String indent = line.substring(0, line.length() - trimmed.length());

                // Strip the "///" prefix and the optional single space that follows it
                // (JEP 467 specifies that one leading space is consumed, matching Javadoc's "* " convention).
                final String withPrefixRemoved =
                        trimmed.length() > 3 && trimmed.charAt(3) == ' ' ? trimmed.substring(4) : trimmed.substring(3);

                // Splitting a CRLF source on "\n" leaves a "\r" on each line; keep it out of the comment text.
                final String content = withPrefixRemoved.endsWith("\r")
                        ? withPrefixRemoved.substring(0, withPrefixRemoved.length() - 1)
                        : withPrefixRemoved;

                // Encode the indent and content; defer actual output until the run ends.
                markdownRun.add(indent + content);

            } else {

                // Non-/// line: flush any accumulated Markdown run first.
                if (!markdownRun.isEmpty()) {
                    flushMarkdownRun(markdownRun, result);
                    markdownRun.clear();
                }

                result.add(line);
            }
        }

        // Flush any trailing Markdown run at end of file.
        if (!markdownRun.isEmpty()) {
            flushMarkdownRun(markdownRun, result);
        }

        return String.join("\n", result);
    }

    /**
     * Converts the accumulated run of Markdown {@code ///} comment lines into a {@code /** ... *&#47;}
     * Javadoc block and appends it to {@code output}.
     *
     * <p>Example: a run with entries {@code ["Controls foo.", "", "Defaults to false."]} and
     * indent {@code "    "} becomes:</p>
     * <pre>
     *     /**
     *      * Controls foo.
     *      *
     *      * Defaults to false.
     *      *&#47;
     * </pre>
     *
     * @param run    Non-empty list of {@code "indent + content"} strings from consecutive {@code ///} lines.
     * @param output The target list to append converted Javadoc lines to.
     */
    private static void flushMarkdownRun(final List<String> run, final List<String> output) {

        // Derive indent from the first line: everything before the first non-whitespace character.
        // (All lines in a run share the same indent by construction in toJavadoc.)
        final String firstLine = run.get(0);
        final String indent = firstLine.substring(
                0, firstLine.length() - firstLine.stripLeading().length());

        // Opening delimiter.
        output.add(indent + "/**");

        // Body: one " * <content>" line per run entry.
        for (final String entry : run) {
            // Entry is "indent + content"; strip the common indent prefix to get just the content.
            final String content = entry.substring(Math.min(indent.length(), entry.length()));
            output.add(indent + " * " + content);
        }

        // Closing delimiter.
        output.add(indent + " */");
    }
}
