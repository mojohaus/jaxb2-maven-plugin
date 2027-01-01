# Agent guide for jaxb2-maven-plugin

## Layout

This is a single-module Maven plugin. The goals are `xjc` and `testXjc` (`XjcMojo`, `TestXjcMojo`,
in `javageneration`) and `schemagen` and `testSchemagen` (`SchemaGenerationMojo`,
`TestSchemaGenerationMojo`, in `schemageneration`). The shared base class is `AbstractJaxbMojo`.
The XJC and Schemagen tools are not taken from the JDK; they come in as the `jaxb-xjc` and
`jaxb-jxc` dependencies.

- The site is built from `src/site/markdown`, including the FAQ (`faq.md`).

## Build gates

- `spotless-maven-plugin` from mojo-parent runs during `process-sources`. Run `mvn spotless:apply`
  before committing. It formats Java with palantir-java-format, sorts the POM, and also reformats
  Markdown, including this file and the README.
- The build compiles with `mojo.java.target` 11, because JAXB 4 needs Java 11.
- The plugin compiles against the Maven 3.9.x release in `mavenVersion` and declares a literal
  Maven 3.9.0 as its `<prerequisites>`; `minimalMavenBuildVersion` holds the build to the same
  floor. Raising `mavenVersion` must not raise the prerequisite.
- Fields of `AbstractJaxbMojo` and the goal classes are plugin parameters; renaming one changes
  the plugin's configuration API.

## Unit tests

For generation fixes, identify the goal and binding version. Use a minimal input and compare the
generated source or schema before and after the fix.

- Unit tests use JUnit 5, under `src/test/java`. Test inputs are in `src/test/resources/testdata` and
  `src/test/resources/testschemas`; use `@TempDir` for anything a test writes.
- `mvn verify` runs the unit tests; the integration tests are skipped without `-P run-its`.

## Integration tests

- They live in `src/it`, one directory per test, and run with the `run-its` profile. The invoker
  execution installs the plugin into `target/local-repo` itself, so no separate `mvn install` is
  needed. Run a subset with:

  ```shell
  mvn -B -P run-its verify -Dinvoker.test=xjc-main,xjc-test
  ```

  The build runs the unit tests first, then the two integration tests. There are no `setup-*`
  projects.

- They run in parallel, one per CPU core (`invoker.parallelThreads` 1C), and every forked Maven
  gets `JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 -XX:+UseSerialGC`. A test must not depend on
  another test's output or on running alone.

- The invoker runs `clean test-compile` in each project, then the `verify.groovy` post-build hook.
  Write `verify.groovy` as `assert` statements. Invoker fails a script whose last expression is
  anything other than `true` or `null`, so a trailing `list.each { }` fails the test; use a `for`
  loop.

- `xjc-main` and `xjc-test` build twice, the second time without `clean` (`invoker.goals.1` and
  `invoker.goals.2` in `invoker.properties`), to check that the generated sources are still compiled
  when generation is skipped.

## Continuous integration

- `.github/workflows/maven.yml` calls the MojoHaus `maven-verify.yml` workflow in `mojohaus/.github`.
  Its default goal activates `run-its` when the profile exists, so the integration tests run in CI.
  The call excludes JDK 8, which cannot run a Java 11 build, and macOS on JDK 21.
- Branches pushed to this repository build under the `push` event.

## Dependencies

- Dependabot updates are monthly and grouped. The pins in `.github/dependabot.yml`, each with its
  reason in a comment there: Maven core artifacts stay below 3.10, Checkstyle below 10, Maven
  Resolver below 2, SLF4J below 2, and `jguru-shared-algorithms-api` below 0.13.0.

## Documentation updates

Update affected docs in the same PR for user or contributor changes. Internal refactors need no docs.

- A new goal or parameter, or a changed default: the mojo Javadoc, which becomes the goal page, and
  the goal list in `src/site/markdown/index.md`.
- New or changed usage: the example page under `src/site/markdown` (`example_xjc_*.md` for
  `xjc` and `testXjc`, `example_schemagen_*.md` for `schemagen` and `testSchemagen`), `filters.md`
  for the file filters, and `faq.md` for recurring questions. Examples use the
  `jakarta.xml.bind` namespace.
- A page added, removed or renamed: the menu in `src/site/site.xml` and the examples table in
  `index.md`. Never rename a published page; its URL is linked from elsewhere.
- Keep requirements, build and release steps in `README.md`.
- Record new conventions, gates and fixtures here.

Check the result with `mvn site` and open `target/site/index.html`.

## Pull requests

- Squash or rebase only. Release Drafter uses PR titles and labels, so describe the change for users.

