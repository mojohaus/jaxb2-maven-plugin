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
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.ArtifactResult;

/**
 * An in-memory {@link RepositorySystem} that resolves artifacts from a fixed map of local files, so tests never
 * contact a remote repository. Only {@code resolveArtifact} is supported; any other call fails the test.
 */
final class StubRepositorySystem {

    private final Map<String, File> files = new HashMap<>();
    private final List<ArtifactRequest> requests = new ArrayList<>();

    /**
     * Registers the file returned for an artifact; {@code null} simulates a resolution without a local file.
     */
    StubRepositorySystem with(final String groupId, final String artifactId, final File file) {
        files.put(groupId + ":" + artifactId, file);
        return this;
    }

    List<ArtifactRequest> requests() {
        return requests;
    }

    RepositorySystem build() {
        return (RepositorySystem) Proxy.newProxyInstance(
                RepositorySystem.class.getClassLoader(),
                new Class<?>[] {RepositorySystem.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "toString":
                            return "StubRepositorySystem";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            break;
                    }
                    if (!"resolveArtifact".equals(method.getName())) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    final ArtifactRequest request = (ArtifactRequest) args[1];
                    requests.add(request);
                    final Artifact artifact = request.getArtifact();
                    final String key = artifact.getGroupId() + ":" + artifact.getArtifactId();
                    final ArtifactResult result = new ArtifactResult(request);
                    if (!files.containsKey(key)) {
                        result.addException(new IllegalStateException("not found: " + artifact));
                        throw new ArtifactResolutionException(List.of(result));
                    }
                    result.setArtifact(artifact.setFile(files.get(key)));
                    return result;
                });
    }
}
