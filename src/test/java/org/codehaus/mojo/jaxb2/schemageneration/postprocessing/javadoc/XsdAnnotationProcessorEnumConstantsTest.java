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

import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.enums.AmericanCoin;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.enums.ExampleEnumHolder;
import org.codehaus.mojo.jaxb2.schemageneration.postprocessing.javadoc.enums.FoodPreference;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XsdAnnotationProcessorEnumConstantsTest extends AbstractSourceCodeAwareNodeProcessingTest {

    @Test
    void validateJavaDocOfNestedEnumAndItsConstantsIsInserted() throws Exception {
        final String processed = processedSchema(DummyMenu.NAMESPACE);

        assertEquals(1, occurrences(processed, "Enum documentation for the nested Course."), processed);
        assertTrue(processed.contains("Constant documentation for STARTER."), processed);
        assertTrue(processed.contains("Constant documentation for DESSERT."), processed);

        assertTrue(processed.contains("Field documentation for day"), processed);
    }

    @Test
    void validateEnumWithoutSourceIsLeftUndocumented() throws Exception {
        // JAXB puts java.time.DayOfWeek in a schema of its own; with no source to read javadoc from, processing
        // that schema must leave its constants alone instead of failing.
        final StringBuilder all = new StringBuilder();
        for (String namespace : namespace2DocumentMap.keySet()) {
            all.append(processedSchema(namespace));
        }
        final String processed = all.toString();
        assertTrue(processed.contains("name=\"dayOfWeek\""), processed);
        assertTrue(processed.contains("<xs:enumeration value=\"MONDAY\"/>"), processed);
    }

    @Test
    void validateJavaDocOfTopLevelEnumConstantsIsInserted() throws Exception {
        final String processed = processedSchema(SomewhatNamedPerson.NAMESPACE);

        assertTrue(processed.contains("Vegan who will neither eat meats nor drink milk."), processed);

        // An @XmlEnumValue renames the constant in the schema.
        assertTrue(processed.contains("A Penny, worth 1 cent."), processed);
    }

    private String processedSchema(final String namespace) throws Exception {
        final Document document = namespace2DocumentMap.get(namespace);
        process(document.getFirstChild(), true, new XsdAnnotationProcessor(docs, new DefaultJavaDocRenderer()));
        return printDocument(document);
    }

    private static int occurrences(final String haystack, final String needle) {
        int count = 0;
        for (int index = haystack.indexOf(needle); index != -1; index = haystack.indexOf(needle, index + 1)) {
            count++;
        }
        return count;
    }

    @Override
    protected List<Class<?>> getJaxbAnnotatedClassesForJaxbContext() {
        return List.of(DummyMenu.class, ExampleEnumHolder.class, FoodPreference.class, AmericanCoin.class);
    }
}
