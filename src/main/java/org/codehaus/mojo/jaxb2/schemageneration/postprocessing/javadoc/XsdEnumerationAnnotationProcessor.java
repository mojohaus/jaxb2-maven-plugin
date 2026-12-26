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

import org.w3c.dom.Node;

/**
 * Retains the enum-only node selection used by callers of the original processor.
 * Use {@link XsdAnnotationProcessor} to document all schema types in one pass.
 */
public class XsdEnumerationAnnotationProcessor extends XsdAnnotationProcessor {
    public XsdEnumerationAnnotationProcessor(final SearchableDocumentation docs, final JavaDocRenderer renderer) {
        super(docs, renderer);
    }

    @Override
    public boolean accept(final Node node) {
        if (node.getNodeType() != Node.ELEMENT_NODE || node.getLocalName() == null) {
            return false;
        }
        final String name = node.getLocalName().trim();
        return "enumeration".equalsIgnoreCase(name) || "simpleType".equalsIgnoreCase(name);
    }
}
