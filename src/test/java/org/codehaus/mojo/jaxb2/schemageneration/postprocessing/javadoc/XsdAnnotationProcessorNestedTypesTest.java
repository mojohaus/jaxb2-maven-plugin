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

import java.util.List;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import static org.junit.jupiter.api.Assertions.assertTrue;

class XsdAnnotationProcessorNestedTypesTest extends AbstractSourceCodeAwareNodeProcessingTest {

    @Test
    void validateJavaDocOfNestedClassesIsInserted() throws Exception {

        // Assemble
        final Document document = namespace2DocumentMap.get(DummyOrder.NAMESPACE);
        final Node rootNode = document.getFirstChild();
        final XsdAnnotationProcessor unitUnderTest = new XsdAnnotationProcessor(docs, new DefaultJavaDocRenderer());

        // Act
        process(rootNode, true, unitUnderTest);

        // Assert
        final String processed = printDocument(document);
        assertTrue(processed.contains("Class documentation for DummyOrder."), processed);
        assertTrue(processed.contains("Field documentation for line."), processed);
        assertTrue(processed.contains("Class documentation for the nested Line."), processed);
        assertTrue(processed.contains("Field documentation for quantity."), processed);
        assertTrue(processed.contains("Field documentation for price."), processed);
        assertTrue(processed.contains("Class documentation for the doubly nested Price."), processed);
        assertTrue(processed.contains("Field documentation for currency."), processed);
    }

    @Override
    protected List<Class<?>> getJaxbAnnotatedClassesForJaxbContext() {
        return List.of(DummyOrder.class);
    }
}
