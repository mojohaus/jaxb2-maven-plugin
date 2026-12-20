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
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.model.Dependency;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.codehaus.mojo.jaxb2.BufferingLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers how {@link XjcMojo} turns configured {@code episodes} and project dependencies into episode bindings.
 * Artifacts are local fixture JARs and resolution goes through {@link StubRepositorySystem}, so no remote
 * repository is contacted.
 */
class XjcMojoEpisodeTest {

    private static final String EPISODE_ENTRY = EpisodeJarSupport.STANDARD_EPISODE_RESOURCE;

    @TempDir
    File tempDir;

    private XjcMojo mojo;
    private BufferingLog log;
    private MavenProject project;
    private StubRepositorySystem repositorySystem;

    @BeforeEach
    void setUp() throws Exception {
        project = new MavenProject();
        project.setFile(new File(tempDir, "pom.xml"));
        project.setArtifacts(new LinkedHashSet<>());

        repositorySystem = new StubRepositorySystem();
        log = new BufferingLog(BufferingLog.LogLevel.DEBUG);

        mojo = new XjcMojo();
        mojo.setLog(log);
        set("project", project);
        set("episodeExtractionDirectory", new File(tempDir, "target/jaxb2/episodes"));
        set("remoteProjectRepositories", List.of());
    }

    @Test
    void noEpisodesConfigured_addsNoBindingsAndResolvesNothing() throws Exception {
        set("repositorySystem", repositorySystem.build());

        assertEquals(List.of(), mojo.getSourceXJBs());
        assertEquals(0, repositorySystem.requests().size());
    }

    @Test
    void explicitEpisode_isResolvedExtractedAndMemoized() throws Exception {
        repositorySystem.with("com.acme", "schema-a", jar("schema-a.jar", EPISODE_ENTRY, "com/acme/A.class"));
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "schema-a", "1.0", false)));

        final List<File> bindings = mojo.getSourceXJBs();

        assertEquals(1, bindings.size());
        final File extracted = bindings.get(0);
        assertTrue(extracted.isFile(), "Episode should be extracted to " + extracted);
        assertTrue(extracted
                .toPath()
                .startsWith(new File(tempDir, "target/jaxb2/episodes")
                        .getCanonicalFile()
                        .toPath()));
        assertEquals("episode of schema-a", Files.readString(extracted.toPath()));

        // A second call reuses the result instead of resolving again.
        assertEquals(bindings, mojo.getSourceXJBs());
        assertEquals(1, repositorySystem.requests().size());
        assertEquals("jar", repositorySystem.requests().get(0).getArtifact().getExtension());
    }

    @Test
    void optionalEpisodeWithoutEpisodeResource_isSkippedWithWarning() throws Exception {
        repositorySystem.with("com.acme", "plain", jar("plain.jar", "com/acme/A.class"));
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "plain", "1.0", true)));

        assertEquals(List.of(), mojo.getSourceXJBs());
        assertTrue(logContains("WARN", "optional episode artifact com.acme:plain:jar:1.0; skipping"));
    }

    @Test
    void requiredEpisodeWithoutEpisodeResource_fails() throws Exception {
        repositorySystem.with("com.acme", "plain", jar("plain.jar", "com/acme/A.class"));
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "plain", "1.0", false)));

        final MojoExecutionException e = assertThrows(MojoExecutionException.class, mojo::getSourceXJBs);
        assertTrue(e.getMessage().contains("No JAXB episode resource found within artifact com.acme:plain:jar:1.0"));
        assertTrue(e.getMessage().contains("<resourcePath>"));
    }

    @Test
    void unresolvableEpisode_failsWithHintToDeclareDependency() throws Exception {
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "missing", "1.0", false)));

        final MojoExecutionException e = assertThrows(MojoExecutionException.class, mojo::getSourceXJBs);
        assertTrue(e.getMessage().startsWith("Could not resolve JAXB episode artifact com.acme:missing:jar:1.0"));
        assertTrue(e.getMessage().contains("<dependency>"));
    }

    @Test
    void episodeResolvedWithoutLocalFile_fails() throws Exception {
        repositorySystem.with("com.acme", "no-file", null);
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "no-file", "1.0", false)));

        final MojoExecutionException e = assertThrows(MojoExecutionException.class, mojo::getSourceXJBs);
        assertTrue(e.getMessage().contains("has no readable local file"));
    }

    @Test
    void episodeWithoutVersion_isRejected() throws Exception {
        set("repositorySystem", repositorySystem.build());
        set("episodes", List.of(episode("com.acme", "schema-a", null, false)));

        assertThrows(NullPointerException.class, mojo::getSourceXJBs);
        assertEquals(0, repositorySystem.requests().size());
    }

    @Test
    void dependencyEpisodes_useOnlyDirectCompileAndRuntimeJars() throws Exception {
        set("repositorySystem", repositorySystem.build());
        set("useDependenciesAsEpisodes", true);

        addArtifact("com.acme", "direct-runtime", "runtime", "jar", jar("direct-runtime.jar", EPISODE_ENTRY), true);
        addArtifact("com.acme", "direct-compile", "compile", "jar", jar("direct-compile.jar", EPISODE_ENTRY), true);
        addArtifact("com.acme", "direct-test", "test", "jar", jar("direct-test.jar", EPISODE_ENTRY), true);
        addArtifact("com.acme", "direct-pom", "compile", "pom", jar("direct-pom.jar", EPISODE_ENTRY), true);
        addArtifact("com.acme", "direct-plain", "compile", "jar", jar("direct-plain.jar", "A.class"), true);
        addArtifact("com.acme", "unresolved", "compile", "jar", null, true);
        addArtifact("com.acme", "transitive", "compile", "jar", jar("transitive.jar", EPISODE_ENTRY), false);

        final List<File> bindings = mojo.getSourceXJBs();

        // Sorted by coordinate, independent of the order of the project's artifacts.
        assertEquals(List.of("episode of direct-compile", "episode of direct-runtime"), contents(bindings));
        assertEquals(0, repositorySystem.requests().size(), "Dependency episodes come from the resolved project");
        assertTrue(logContains("DEBUG", "Ignoring transitive dependency com.acme:transitive:jar:1.0"));
        assertTrue(logContains("DEBUG", "No JAXB episode resource within dependency com.acme:direct-plain:jar:1.0"));
    }

    @Test
    void dependencyEpisodes_includeTransitiveWhenEnabled() throws Exception {
        set("repositorySystem", repositorySystem.build());
        set("useDependenciesAsEpisodes", true);
        set("includeTransitiveEpisodes", true);

        addArtifact("com.acme", "transitive", "compile", "jar", jar("transitive.jar", EPISODE_ENTRY), false);
        addArtifact("com.acme", "direct", "compile", "jar", jar("direct.jar", EPISODE_ENTRY), true);

        assertEquals(List.of("episode of direct", "episode of transitive"), contents(mojo.getSourceXJBs()));
    }

    @Test
    void episodeConfiguredExplicitlyAndAsDependency_isBoundOnce() throws Exception {
        final File schemaJar = jar("schema-a.jar", EPISODE_ENTRY);
        repositorySystem.with("com.acme", "schema-a", schemaJar);
        set("repositorySystem", repositorySystem.build());
        set("useDependenciesAsEpisodes", true);
        set("episodes", List.of(episode("com.acme", "schema-a", "1.0", false)));
        addArtifact("com.acme", "schema-a", "compile", "jar", schemaJar, true);

        assertEquals(List.of("episode of schema-a"), contents(mojo.getSourceXJBs()));
    }

    //
    // Helpers
    //

    private static EpisodeArtifact episode(
            final String groupId, final String artifactId, final String version, final boolean optional) {
        final EpisodeArtifact toReturn = new EpisodeArtifact();
        toReturn.setGroupId(groupId);
        toReturn.setArtifactId(artifactId);
        toReturn.setVersion(version);
        toReturn.setOptional(optional);
        return toReturn;
    }

    /**
     * Writes a JAR whose episode entry, if any, contains {@code episode of <name without .jar>}.
     */
    private File jar(final String name, final String... entries) throws IOException {
        final File toReturn = new File(tempDir, "repo/" + name);
        Files.createDirectories(toReturn.getParentFile().toPath());
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(toReturn.toPath()))) {
            for (String entry : entries) {
                out.putNextEntry(new JarEntry(entry));
                if (entry.equals(EPISODE_ENTRY)) {
                    out.write(("episode of " + name.replace(".jar", "")).getBytes());
                }
                out.closeEntry();
            }
        }
        return toReturn;
    }

    private void addArtifact(
            final String groupId,
            final String artifactId,
            final String scope,
            final String type,
            final File file,
            final boolean direct) {
        final Artifact artifact =
                new DefaultArtifact(groupId, artifactId, "1.0", scope, type, null, new DefaultArtifactHandler(type));
        artifact.setFile(file);
        final Set<Artifact> artifacts = new LinkedHashSet<>(project.getArtifacts());
        artifacts.add(artifact);
        project.setArtifacts(artifacts);

        if (direct) {
            final Dependency dependency = new Dependency();
            dependency.setGroupId(groupId);
            dependency.setArtifactId(artifactId);
            dependency.setVersion("1.0");
            dependency.setScope(scope);
            dependency.setType(type);
            final List<Dependency> dependencies = new ArrayList<>(project.getDependencies());
            dependencies.add(dependency);
            project.setDependencies(dependencies);
        }
    }

    private static List<String> contents(final List<File> files) throws IOException {
        final List<String> toReturn = new ArrayList<>();
        for (File current : files) {
            toReturn.add(Files.readString(current.toPath()));
        }
        return toReturn;
    }

    private boolean logContains(final String level, final String text) {
        return log.getLogBuffer().keySet().stream().anyMatch(k -> k.contains("(" + level + ")") && k.contains(text));
    }

    private void set(final String fieldName, final Object value) throws ReflectiveOperationException {
        for (Class<?> type = mojo.getClass(); type != null; type = type.getSuperclass()) {
            try {
                final Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(mojo, value);
                return;
            } catch (NoSuchFieldException ignored) {
                // Look in the superclass.
            }
        }
        throw new NoSuchFieldException(fieldName);
    }
}
