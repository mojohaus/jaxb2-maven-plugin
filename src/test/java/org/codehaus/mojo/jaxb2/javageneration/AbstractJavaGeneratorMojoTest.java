package org.codehaus.mojo.jaxb2.javageneration;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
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
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.maven.model.Resource;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.apache.maven.settings.Proxy;
import org.apache.maven.settings.Settings;
import org.codehaus.mojo.jaxb2.AbstractJaxbMojo;
import org.codehaus.mojo.jaxb2.BufferingLog;
import org.codehaus.mojo.jaxb2.shared.environment.EnvironmentFacet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sonatype.plexus.build.incremental.DefaultBuildContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractJavaGeneratorMojoTest {

    private static class TestableJavaGeneratorMojo extends AbstractJavaGeneratorMojo {
        private File outputDirectory;
        private List<Path> sources = List.of();
        private List<Path> xjbFiles = List.of();

        TestableJavaGeneratorMojo() {
            this.sourceType = SourceContentType.XmlSchema;
            this.settings = new Settings();
        }

        void setOutputDirectory(final File outputDirectory) {
            this.outputDirectory = outputDirectory;
        }

        void setStaleFileDirectory(final File staleFileDirectory) {
            this.staleFileDirectory = staleFileDirectory;
        }

        void setExtraFacets(final List<EnvironmentFacet> extraFacets) {
            this.extraFacets = extraFacets;
        }

        void logSystemProperties() {
            logSystemPropertiesAndBasedir();
        }

        void setSources(final List<File> sources) {
            this.sources = sources.stream().map(File::toPath).collect(Collectors.toList());
        }

        void setSourceXJBs(final List<File> xjbFiles) {
            this.xjbFiles = xjbFiles.stream().map(File::toPath).collect(Collectors.toList());
        }

        @Override
        protected List<Path> getSources() {
            return sources;
        }

        @Override
        protected List<Path> getSourceXJBs() throws MojoExecutionException {
            return xjbFiles;
        }

        @Override
        protected String getStaleFileName() {
            return "staleFlag";
        }

        @Override
        protected File getOutputDirectory() {
            return outputDirectory;
        }

        @Override
        protected void addGeneratedSourcesToProjectSourceRoot(final String canonicalPathToOutputDirectory) {}

        @Override
        protected boolean shouldExecutionBeSkipped() {
            return false;
        }

        @Override
        protected List<String> getClasspath() {
            return List.of();
        }

        @Override
        protected void addResource(final Resource resource) {}

        File getStaleFlagFile() {
            return getStaleFile().toFile();
        }
    }

    private TestableJavaGeneratorMojo mojo;

    @BeforeEach
    void setUp(@TempDir final File tempDir) throws Exception {
        mojo = new TestableJavaGeneratorMojo();
        mojo.setLog(new BufferingLog(BufferingLog.LogLevel.DEBUG));
        mojo.setOutputDirectory(new File(tempDir, "output"));
        final File fakeSchema = new File(tempDir, "schema.xsd");
        assertTrue(fakeSchema.createNewFile());
        mojo.setSources(List.of(fakeSchema));
    }

    @Test
    void validateAutoNameResolutionFalseByDefault() {
        assertFalse(mojo.autoNameResolution);
    }

    @Test
    void validateAutoNameResolutionNotAddedWhenFalse() throws Exception {
        mojo.autoNameResolution = false;

        final List<String> arguments = Arrays.asList(mojo.getXjcArguments("target/classes", null));

        assertFalse(arguments.contains("-XautoNameResolution"));
    }

    @Test
    void validateAutoNameResolutionAddedWhenTrue() throws Exception {
        mojo.autoNameResolution = true;

        final List<String> arguments = Arrays.asList(mojo.getXjcArguments("target/classes", null));

        assertTrue(arguments.contains("-XautoNameResolution"));
    }

    @Test
    void validateReGenerationRequiredWhenOutputDirDoesNotExist(@TempDir final File tempDir) throws Exception {
        mojo.setOutputDirectory(new File(tempDir, "does-not-exist"));
        mojo.setStaleFileDirectory(tempDir);

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationRequiredWhenOutputDirIsEmpty(@TempDir final File tempDir) throws Exception {
        final File emptyOutDir = new File(tempDir, "emptyOutput");
        assertTrue(emptyOutDir.mkdirs());
        mojo.setOutputDirectory(emptyOutDir);
        mojo.setStaleFileDirectory(tempDir);

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationRequiredWhenOutputDirHasOnlyEmptySubdirectories(@TempDir final File tempDir)
            throws Exception {
        final File emptyOutDir = new File(tempDir, "nestedEmpty/sub/pkg");
        assertTrue(emptyOutDir.mkdirs());
        mojo.setOutputDirectory(new File(tempDir, "nestedEmpty"));
        mojo.setStaleFileDirectory(tempDir);

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationNotRequiredWhenOutputDirHasFilesAndStaleFileFresh(@TempDir final File tempDir)
            throws Exception {
        final File outDir = new File(tempDir, "regen-output");
        assertTrue(outDir.mkdirs());
        final File generatedSource = new File(outDir, "Generated.java");
        assertTrue(generatedSource.createNewFile());

        final File staleFileDir = new File(tempDir, "staleDir");
        assertTrue(staleFileDir.mkdirs());
        mojo.setOutputDirectory(outDir);
        mojo.setStaleFileDirectory(staleFileDir);

        final File sourceFile = new File(tempDir, "regen-schema.xsd");
        assertTrue(sourceFile.createNewFile());
        sourceFile.setLastModified(1000L);
        mojo.setSources(List.of(sourceFile));

        final File staleFile = mojo.getStaleFlagFile();
        assertTrue(staleFile.createNewFile());
        staleFile.setLastModified(2000L);

        // All sources older than staleFile and outputDir contains files -> generation NOT required
        assertFalse(mojo.isReGenerationRequired());

        // But if output directory is deleted, re-generation IS required even though staleFile is fresh (Issue #64)
        assertTrue(generatedSource.delete());
        assertTrue(outDir.delete());
        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationRequiredWhenStaleFileIsMissing(@TempDir final File tempDir) throws Exception {
        final File source = givenUpToDateOutput(tempDir);
        assertFalse(mojo.isReGenerationRequired());

        assertTrue(mojo.getStaleFlagFile().delete());

        assertTrue(mojo.isReGenerationRequired());
        assertTrue(source.isFile());
    }

    @Test
    void validateReGenerationRequiredWhenSourceIsNewerThanStaleFile(@TempDir final File tempDir) throws Exception {
        final File source = givenUpToDateOutput(tempDir);
        assertFalse(mojo.isReGenerationRequired());

        assertTrue(source.setLastModified(3000L));

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationRequiredWhenSourceCannotBeRead(@TempDir final File tempDir) throws Exception {
        givenUpToDateOutput(tempDir);
        mojo.setSources(List.of(new File(tempDir, "deleted.xsd")));

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateReGenerationRequiredWhenXjbIsNewerThanStaleFile(@TempDir final File tempDir) throws Exception {
        givenUpToDateOutput(tempDir);
        final File olderXjb = new File(tempDir, "older.xjb");
        final File newerXjb = new File(tempDir, "newer.xjb");
        assertTrue(olderXjb.createNewFile());
        assertTrue(newerXjb.createNewFile());
        assertTrue(olderXjb.setLastModified(1000L));
        assertTrue(newerXjb.setLastModified(1000L));
        mojo.setSourceXJBs(List.of(olderXjb, newerXjb));
        assertFalse(mojo.isReGenerationRequired());

        assertTrue(newerXjb.setLastModified(3000L));

        assertTrue(mojo.isReGenerationRequired());
    }

    @Test
    void validateSourceArgumentsMatchTheirFileUrls(@TempDir final File tempDir) throws Exception {
        final File plain = new File(tempDir, "plain.xsd");
        final File nonAscii = new File(tempDir, "\u00e6\u00f8\u00e5.xsd");
        final File withDots = new File(tempDir, "sub/../dots.xsd");
        assertTrue(plain.createNewFile());
        assertTrue(nonAscii.createNewFile());
        assertTrue(new File(tempDir, "sub").mkdirs());
        assertTrue(withDots.createNewFile());
        mojo.setSources(List.of(plain, nonAscii, withDots));

        final List<String> arguments = Arrays.asList(mojo.getXjcArguments("target/classes", null));

        // Each source is passed as the path of its file: URL, or as that URL when the path is not ASCII.
        assertEquals(
                List.of(
                        expectedSourceArgument(plain),
                        nonAscii.toURI().normalize().toURL().toURI().toASCIIString(),
                        expectedSourceArgument(withDots)),
                arguments.subList(arguments.size() - 3, arguments.size()));
        assertFalse(arguments.get(arguments.size() - 1).contains(".."));
    }

    private static String expectedSourceArgument(final File source) throws Exception {
        final URI uri = source.toURI().normalize().toURL().toURI();
        final String path = new File(uri).getPath();
        return StandardCharsets.US_ASCII.newEncoder().canEncode(path) ? path : uri.toASCIIString();
    }

    @Test
    void validateSourceXsdsAreCopiedUnderTheirOwnNames(@TempDir final File tempDir) throws Exception {
        final File withSpace = new File(tempDir, "with space.xsd");
        final File nonAscii = new File(tempDir, "\u00e6\u00f8\u00e5.xsd");
        Files.writeString(withSpace.toPath(), "<schema-with-space/>");
        Files.writeString(nonAscii.toPath(), "<schema-non-ascii/>");
        mojo.setSources(List.of(withSpace, nonAscii));
        final File target = new File(tempDir, "classes/META-INF/xsd");

        mojo.copySourceXsds(target);

        assertEquals(
                List.of("with space.xsd", "\u00e6\u00f8\u00e5.xsd"),
                Arrays.asList(target.list()).stream().sorted().collect(Collectors.toList()));
        assertEquals("<schema-with-space/>", Files.readString(new File(target, "with space.xsd").toPath()));
        assertEquals("<schema-non-ascii/>", Files.readString(new File(target, "\u00e6\u00f8\u00e5.xsd").toPath()));
    }

    @Test
    void validateCopyOverAnEarlierBuildLogsNoWarning(@TempDir final File tempDir) throws Exception {
        final File source = new File(tempDir, "schema.xsd");
        Files.writeString(source.toPath(), "<first/>");
        mojo.setSources(List.of(source));
        final File target = new File(tempDir, "classes/xsd");
        mojo.copySourceXsds(target);
        Files.writeString(source.toPath(), "<second/>");
        ((BufferingLog) mojo.getLog()).getAndResetLogBuffer();

        mojo.copySourceXsds(target);

        assertEquals("<second/>", Files.readString(new File(target, "schema.xsd").toPath()));
        final String logged =
                String.join("\n", ((BufferingLog) mojo.getLog()).getLogBuffer().keySet());
        assertFalse(logged.contains("(WARN)"), logged);
    }

    @Test
    void validateSourcesWithTheSameNameWarnAndKeepTheLast(@TempDir final File tempDir) throws Exception {
        final File first = new File(tempDir, "a/schema.xsd");
        final File second = new File(tempDir, "b/schema.xsd");
        Files.createDirectories(first.getParentFile().toPath());
        Files.createDirectories(second.getParentFile().toPath());
        Files.writeString(first.toPath(), "<from-a/>");
        Files.writeString(second.toPath(), "<from-b/>");
        mojo.setSources(List.of(first, second));
        final File target = new File(tempDir, "classes/xsd");
        ((BufferingLog) mojo.getLog()).getAndResetLogBuffer();

        mojo.copySourceXsds(target);

        assertEquals("<from-b/>", Files.readString(new File(target, "schema.xsd").toPath()));
        final List<String> warnings = ((BufferingLog) mojo.getLog())
                .getLogBuffer().keySet().stream()
                        .filter(entry -> entry.contains("(WARN)"))
                        .collect(Collectors.toList());
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("[" + first.toPath() + "] and [" + second.toPath() + "]"), warnings.get(0));
        assertTrue(warnings.get(0).contains("Only [" + second.toPath() + "] is copied"), warnings.get(0));
    }

    /**
     * Creates a non-empty output directory, one source last modified at 1000 and a stale file at 2000,
     * so that no re-generation is required until the test changes one of them.
     *
     * @return the source file.
     */
    private File givenUpToDateOutput(final File tempDir) throws Exception {
        final File outDir = new File(tempDir, "up-to-date-output");
        assertTrue(outDir.mkdirs());
        assertTrue(new File(outDir, "Generated.java").createNewFile());
        mojo.setOutputDirectory(outDir);

        final File staleFileDir = new File(tempDir, "up-to-date-stale");
        assertTrue(staleFileDir.mkdirs());
        mojo.setStaleFileDirectory(staleFileDir);

        final File source = new File(tempDir, "up-to-date.xsd");
        assertTrue(source.createNewFile());
        assertTrue(source.setLastModified(1000L));
        mojo.setSources(List.of(source));

        final File staleFile = mojo.getStaleFlagFile();
        assertTrue(staleFile.createNewFile());
        assertTrue(staleFile.setLastModified(2000L));
        return source;
    }

    @Test
    void validateNoHttpProxyArgumentWithoutActiveProxy() throws Exception {
        final Proxy inactive = proxy("proxy.example", 3128, "jane", "secret");
        inactive.setActive(false);
        mojo.settings.addProxy(inactive);

        assertFalse(Arrays.asList(mojo.getXjcArguments("target/classes", null)).contains("-httpproxy"));
    }

    @Test
    void validateNoHttpProxyArgumentWithoutSettings() throws Exception {
        mojo.settings = null;

        assertFalse(Arrays.asList(mojo.getXjcArguments("target/classes", null)).contains("-httpproxy"));
    }

    @Test
    void validateHttpProxyArgumentWithHostAndPort() throws Exception {
        mojo.settings.addProxy(proxy("proxy.example", 3128, null, null));

        assertEquals("proxy.example:3128", httpProxyArgument());
    }

    @Test
    void validateHttpProxyArgumentWithUsername() throws Exception {
        mojo.settings.addProxy(proxy("proxy.example", 3128, "jane", null));

        assertEquals("jane@proxy.example:3128", httpProxyArgument());
    }

    @Test
    void validateHttpProxyArgumentWithUsernameAndPassword() throws Exception {
        mojo.settings.addProxy(proxy("proxy.example", 3128, "jane", "secret"));

        assertEquals("jane:secret@proxy.example:3128", httpProxyArgument());
    }

    @Test
    void validateExtraFacetsWrapTheXjcRun(@TempDir final File tempDir) throws Exception {
        final List<String> events = new ArrayList<>();
        givenExecutableMojo(tempDir, VALID_SCHEMA, events);

        assertTrue(mojo.performExecution());

        assertEquals(List.of("setup", "restore"), events);
        assertTrue(
                new File(tempDir, "generated/com/example/Greeting.java").isFile(),
                "XJC should have generated Greeting.java");
    }

    @Test
    void validateXjcFailureListsTheSourcesAndRestoresExtraFacets(@TempDir final File tempDir) throws Exception {
        final List<String> events = new ArrayList<>();
        final File schema = givenExecutableMojo(tempDir, "<not-a-schema", events);

        final MojoExecutionException e = assertThrows(MojoExecutionException.class, mojo::performExecution);

        assertTrue(e.getMessage().contains("[XJC Error]"), e.getMessage());
        assertTrue(e.getMessage().contains("| 0: " + schema.getPath()), e.getMessage());
        assertEquals(List.of("setup", "restore"), events, "Facets are restored when XJC fails");
    }

    @Test
    void validateProxyPasswordIsMaskedInTheDebugLog() throws Exception {
        mojo.settings.addProxy(proxy("proxy.example", 3128, "jane", "secret"));

        assertEquals("jane:secret@proxy.example:3128", httpProxyArgument(), "XJC gets the real password");
        final List<String> logged =
                new ArrayList<>(((BufferingLog) mojo.getLog()).getLogBuffer().keySet());
        assertTrue(logged.stream().noneMatch(entry -> entry.contains("secret")), "Password logged: " + logged);
        assertTrue(logged.stream().anyMatch(entry -> entry.contains("jane:****@proxy.example:3128")));
    }

    @Test
    void validateMaskingKeepsProxyValuesWithoutPassword() {
        assertEquals(
                Arrays.asList("-httpproxy", "proxy.example:3128"),
                Arrays.asList(AbstractJavaGeneratorMojo.withMaskedProxyPassword(
                        new String[] {"-httpproxy", "proxy.example:3128"})));
        assertEquals(
                Arrays.asList("-httpproxy", "jane@proxy.example:3128"),
                Arrays.asList(AbstractJavaGeneratorMojo.withMaskedProxyPassword(
                        new String[] {"-httpproxy", "jane@proxy.example:3128"})));
        assertEquals(
                Arrays.asList("-httpproxy", "jane:****@proxy.example:3128"),
                Arrays.asList(AbstractJavaGeneratorMojo.withMaskedProxyPassword(
                        new String[] {"-httpproxy", "jane:p@ss:w@proxy.example:3128"})));
        assertEquals(
                Arrays.asList("-d", "out", "-httpproxy"),
                Arrays.asList(
                        AbstractJavaGeneratorMojo.withMaskedProxyPassword(new String[] {"-d", "out", "-httpproxy"})));
    }

    @Test
    void validatePasswordSystemPropertiesAreMaskedInTheDebugLog(@TempDir final File tempDir) throws Exception {
        final MavenProject project = new MavenProject();
        project.setFile(new File(tempDir, "pom.xml"));
        inject("project", project);
        final String key = "jaxb2.test.proxyPassword";
        System.setProperty(key, "secret-property");
        try {
            mojo.logSystemProperties();
        } finally {
            System.clearProperty(key);
        }

        final String logged =
                String.join("\n", ((BufferingLog) mojo.getLog()).getLogBuffer().keySet());
        assertFalse(logged.contains("secret-property"), "Password property logged");
        assertTrue(logged.contains("[" + key + "]: ****"), logged);
    }

    private static final String VALID_SCHEMA = "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\"\n"
            + "           targetNamespace=\"urn:example\" elementFormDefault=\"qualified\">\n"
            + "  <xs:element name=\"greeting\" type=\"xs:string\"/>\n"
            + "  <xs:complexType name=\"Greeting\"><xs:sequence>\n"
            + "    <xs:element name=\"text\" type=\"xs:string\"/>\n"
            + "  </xs:sequence></xs:complexType>\n"
            + "</xs:schema>\n";

    /**
     * Prepares {@link #mojo} to run XJC in-process on a single schema, with a facet that records its lifecycle.
     *
     * @return the schema file.
     */
    private File givenExecutableMojo(final File tempDir, final String schemaContent, final List<String> events)
            throws Exception {
        final File schema = new File(tempDir, "greeting.xsd");
        Files.writeString(schema.toPath(), schemaContent, StandardCharsets.UTF_8);
        mojo.setSources(List.of(schema));
        mojo.setOutputDirectory(new File(tempDir, "generated"));
        mojo.setStaleFileDirectory(tempDir);
        mojo.packageName = "com.example";
        mojo.setExtraFacets(List.of(new EnvironmentFacet() {
            @Override
            public void setup() {
                events.add("setup");
            }

            @Override
            public void restore() {
                events.add("restore");
            }
        }));
        final MavenProject project = new MavenProject();
        project.setFile(new File(tempDir, "pom.xml"));
        inject("project", project);
        inject("buildContext", new DefaultBuildContext());
        return schema;
    }

    private void inject(final String fieldName, final Object value) throws ReflectiveOperationException {
        final Field field = AbstractJaxbMojo.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(mojo, value);
    }

    private String httpProxyArgument() throws Exception {
        final List<String> arguments = Arrays.asList(mojo.getXjcArguments("target/classes", null));
        final int index = arguments.indexOf("-httpproxy");
        assertTrue(index >= 0, "Expected -httpproxy in " + arguments);
        return arguments.get(index + 1);
    }

    private static Proxy proxy(final String host, final int port, final String username, final String password) {
        final Proxy toReturn = new Proxy();
        toReturn.setHost(host);
        toReturn.setPort(port);
        toReturn.setUsername(username);
        toReturn.setPassword(password);
        return toReturn;
    }
}
