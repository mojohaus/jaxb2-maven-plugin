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

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

/**
 * Class documentation for DummyOrder.
 */
@XmlRootElement
@XmlType(namespace = DummyOrder.NAMESPACE)
@XmlAccessorType(XmlAccessType.FIELD)
public class DummyOrder {

    public static final String NAMESPACE = "http://example.com/order";

    /**
     * Field documentation for line.
     */
    @XmlElement(required = true)
    private Line line;

    /**
     * Class documentation for the nested Line.
     */
    @XmlType(namespace = DummyOrder.NAMESPACE)
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Line {

        /**
         * Field documentation for quantity.
         */
        @XmlElement(required = true)
        private int quantity;

        /**
         * Field documentation for price.
         */
        @XmlElement(required = true)
        private Price price;

        /**
         * Class documentation for the doubly nested Price.
         */
        @XmlType(namespace = DummyOrder.NAMESPACE)
        @XmlAccessorType(XmlAccessType.FIELD)
        public static class Price {

            /**
             * Field documentation for currency.
             */
            @XmlElement(required = true)
            private String currency;
        }
    }
}
