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

import java.time.DayOfWeek;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;

/**
 * Class documentation for DummyMenu.
 */
@XmlRootElement
@XmlType(namespace = DummyMenu.NAMESPACE)
@XmlAccessorType(XmlAccessType.FIELD)
public class DummyMenu {

    public static final String NAMESPACE = "http://example.com/menu";

    /**
     * Field documentation for course.
     */
    @XmlElement(required = true)
    private Course course;

    /**
     * Field documentation for day, whose enum has no source to read javadoc from.
     */
    @XmlElement(required = true)
    private DayOfWeek day;

    /**
     * Enum documentation for the nested Course.
     */
    @XmlType(namespace = DummyMenu.NAMESPACE)
    @XmlEnum(String.class)
    public enum Course {

        /**
         * Constant documentation for STARTER.
         */
        STARTER,

        /**
         * Constant documentation for DESSERT.
         */
        DESSERT
    }
}
