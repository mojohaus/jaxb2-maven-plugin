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

File addressType = new File(basedir,'target/generated-test-sources/jaxb/com/example/myschema/AddressType.java')
assert addressType.exists()

File mainSources = new File(basedir,'target/generated-sources/jaxb/')
assert !mainSources.exists()

File addressTypeCompiled = new File(basedir,'target/test-classes/com/example/myschema/AddressType.class')
assert addressTypeCompiled.exists()

// The second build must have skipped generation; otherwise it doesn't test what it is meant to test.
File buildLog = new File(basedir,'build.log')
assert buildLog.text.contains('No changes detected in schema or binding files - skipping JAXB generation.')
