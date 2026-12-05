JaCoCo with coverage-suppression filters
========================================

This is a fork of [JaCoCo](https://github.com/jacoco/jacoco), version 0.8.16-DRC: upstream release
0.8.16 plus the changes below. It changes only how coverage is counted and reported, so that code which
can't run in a correct program doesn't show up as missed. The agent's `.exec` file format, the
command-line interface and the reports are unchanged. It measures the test coverage of
[OpenJML](https://github.com/OpenJML/OpenJML) and [jSMTLIB](https://github.com/smtlib/jSMTLIB), and
[coverage-analyzer](https://github.com/davidcok/coverage-analyzer) analyzes its data.

The work is on the branch `coverage-suppression-filters` (this repository's default branch);
`master` is an unmodified (older) copy of upstream's `master`.

## What is different from stock JaCoCo

1. **Calls that never return.** `System.exit` and `Runtime.halt` never return, so stock JaCoCo's
   probe after such a call never fires, and a call that ran is reported as not covered. This fork
   puts the probe before the call, so the call shows as covered when it is reached.
2. **Dead code after those calls** (`KnownTerminatorReturnFilter`). The compiler-generated
   `return` (the closing brace) after a terminator call at the end of a method is reported as
   empty rather than missed, and so is a "construct an exception and throw it" tail right after
   such a call.
3. **Intentionally unreachable code** (`NeverExecutedFilter`). A block whose first statement is a
   call to a public static no-argument `void` method named `jacocoNeverExecuted`, in any class, is
   treated as deliberately dead: the block, and the branches that lead into it, are left out of
   the counts. The body of `jacocoNeverExecuted` itself is ignored too. The block can be the body
   of an `if` or `else`, a `switch` case, a loop body or a `catch` block. A marker that is not the
   first statement of its block is ignored, with a warning (`java.util.logging`) that gives the
   file and line.

Because of change 1, this build places some probes differently from stock JaCoCo. Analyze its
`.exec` files with the `jacococli.jar` and `org.jacoco.core` of the same build; data recorded with
one build and read with another can be attributed to the wrong lines.

## Building

Requirements: JDK 21 or later, and `make`. The Maven wrapper (`mvnw`) downloads the Maven version
the build needs.

    git clone -b coverage-suppression-filters https://github.com/davidcok/jacoco.git
    cd jacoco
    make build

`make build` runs `mvnw clean verify` in `org.jacoco.build`, which compiles everything and runs
the full test suite, including the validation tests for the filters above. It skips the
`org.jacoco.benchmarks` module: its JOL memory test attaches the HotSpot Serviceability Agent to
its parent JVM, which crashes macOS Terminal.app. To skip the tests:
`cd org.jacoco.build; ../mvnw clean verify -DskipTests`.

The jars you need afterwards:

| File | What it is |
| --- | --- |
| `org.jacoco.agent/target/classes/jacocoagent.jar` | the Java agent that records coverage |
| `org.jacoco.cli/target/org.jacoco.cli-<version>-nodeps.jar` | the command-line tool (reports, merging); usually renamed `jacococli.jar` |
| `org.jacoco.core/target/org.jacoco.core-<version>.jar` | the core library, for tools that read `.exec` files (e.g. coverage-analyzer) |
| `asm`, `asm-commons`, `asm-tree` jars in `~/.m2/repository/org/ow2/asm/` | ASM, which `org.jacoco.core` needs |

`make copy` builds and then copies all six, under fixed names (`jacocoagent.jar`, `jacococli.jar`,
`org.jacoco.core.jar`, `asm.jar`, `asm-commons.jar`, `asm-tree.jar`), into the `jacoco/lib`
folders of local OpenJML and jSMTLIB checkouts. Their locations are the Makefile variables
`OPENJML` and `SMTLIB`; override them on the command line:

    make copy OPENJML=/path/to/OpenJML/OpenJMLTest/jacoco/lib SMTLIB=/path/to/jSMTLIB/SMTTests/jacoco/lib

## Using it

Use it exactly like stock JaCoCo ([agent options](https://www.jacoco.org/jacoco/trunk/doc/agent.html),
[command-line interface](https://www.jacoco.org/jacoco/trunk/doc/cli.html)). For example:

    java -javaagent:jacocoagent.jar=destfile=cov/run.exec,includes=com.example.* -cp classes com.example.Main
    java -jar jacococli.jar report cov/run.exec --classfiles classes --sourcefiles src --html cov/html

Changes 1 and 2 need nothing from you. To mark dead code (change 3), add a method like this to
your project; the name and signature matter, the class does not:

```java
public final class Utils {
    /** Marks the block it begins as dead code in a correct program; JaCoCo leaves that block out
     *  of the coverage counts. Must be the first statement of the block. */
    public static void jacocoNeverExecuted() {
        // Reaching it means the "dead" code ran: report it
        new RuntimeException("Utils.jacocoNeverExecuted is unexpectedly called").printStackTrace();
    }
}
```

and call it as the first statement of each block that can't run:

```java
if (!(sym instanceof ClassSymbol)) {
    Utils.jacocoNeverExecuted(); // only reachable through an implementation bug
    throw new IllegalStateException("unexpected symbol " + sym);
}

try {
    return Integer.parseInt(digits); // digits was already checked
} catch (NumberFormatException e) {
    Utils.jacocoNeverExecuted();
    return 0;
}
```

The method runs normally if it is ever called, so it is a good place to log or fail. OpenJML's
`org.jmlspecs.openjml.Utils.jacocoNeverExecuted` and jSMTLIB's `org.smtlib.Utils.jacocoNeverExecuted`
are examples.

## Keeping up with upstream

To move the fork onto a newer upstream:

    git remote add upstream https://github.com/jacoco/jacoco.git   # once
    git fetch upstream
    git rebase upstream/master coverage-suppression-filters

then `make build` to rerun the tests. The fork's changes are mostly in new files (the two filters
and their tests, in `org.jacoco.core` and `org.jacoco.core.test.validation.java*`), plus the probe
placement in `org.jacoco.core/src/org/jacoco/core/internal/flow/` and `.../internal/instr/MethodInstrumenter.java`.

## License

Like JaCoCo, this fork is distributed under the [Eclipse Public License 2.0](LICENSE.md).

The upstream JaCoCo README follows.

---

JaCoCo Java Code Coverage Library
=================================

[![Build Status](https://dev.azure.com/jacoco-org/JaCoCo/_apis/build/status/JaCoCo?branchName=master)](https://dev.azure.com/jacoco-org/JaCoCo/_build/latest?definitionId=1&branchName=master)
[![Maven Central](https://img.shields.io/maven-central/v/org.jacoco/jacoco.svg)](https://central.sonatype.com/namespace/org.jacoco)

JaCoCo is a free Java code coverage library distributed under the Eclipse Public
License.

## Starting Points

*   I want to use JaCoCo → [Download](https://www.jacoco.org/jacoco/), [Maven](https://www.jacoco.org/jacoco/trunk/doc/maven.html), [Ant](https://www.jacoco.org/jacoco/trunk/doc/ant.html), [CLI](https://www.jacoco.org/jacoco/trunk/doc/cli.html), [Other](https://www.jacoco.org/jacoco/trunk/doc/integrations.html)
*   I want to know how JaCoCo works → [Documentation](http://www.jacoco.org/jacoco/trunk/doc/)
*   I have a question → [FAQ](http://www.jacoco.org/jacoco/trunk/doc/faq.html), [Documentation](http://www.jacoco.org/jacoco/trunk/doc/), [User Forum](https://groups.google.com/forum/?fromgroups=#!forum/jacoco)
*   I found a bug → [Bug Report](https://github.com/jacoco/jacoco/issues/new/choose)
*   I have an idea → [User Forum](https://groups.google.com/forum/?fromgroups=#!forum/jacoco), [Feature Request](https://github.com/jacoco/jacoco/issues/new/choose)
