VERSION := $(shell grep -m1 '<version>' org.jacoco.build/pom.xml | sed 's/.*<version>//;s/<.*//')
ASM     := $(shell grep -m1 '<asm.version>' org.jacoco.build/pom.xml | sed 's/.*<asm.version>//;s/<.*//')
M2      := $(HOME)/.m2/repository

SMTLIB  := $(HOME)/projects/jSMTLIB/SMTTests/jacoco/lib
OPENJML := $(HOME)/projects/OpenJML21/OpenJML/OpenJMLTest/jacoco/lib

## Skips org.jacoco.benchmarks: its JOL test attaches the HotSpot agent to its parent JVM,
## which crashes macOS Terminal.app (and everything running in it).
build:
	cd org.jacoco.build; ../mvnw clean verify -pl '!:org.jacoco.benchmarks'

## Copies one build's agent and CLI into each project, together with that same build's
## org.jacoco.core and the ASM jars it needs. Tools that analyze the agent's .exec files
## against class files (e.g. coverage-analyzer, which maps probes back to source lines) must
## use exactly the core the agent was built from -- this build instruments differently from
## stock JaCoCo (pre-call probes for System.exit/Runtime.halt) -- so the four always travel
## together. The ASM jars come from the local Maven repository, where the build resolved them.
define copy_to
	rm -f $(1)/jacocoant.jar \
	      $(1)/org.jacoco.agent-*.jar $(1)/org.jacoco.ant-*.jar \
	      $(1)/org.jacoco.core-*.jar  $(1)/org.jacoco.report-*.jar
	cp org.jacoco.agent/target/classes/jacocoagent.jar $(1)/jacocoagent.jar
	cp org.jacoco.cli/target/org.jacoco.cli-$(VERSION)-nodeps.jar $(1)/jacococli.jar
	cp org.jacoco.core/target/org.jacoco.core-$(VERSION).jar $(1)/org.jacoco.core.jar
	cp $(M2)/org/ow2/asm/asm/$(ASM)/asm-$(ASM).jar $(1)/asm.jar
	cp $(M2)/org/ow2/asm/asm-commons/$(ASM)/asm-commons-$(ASM).jar $(1)/asm-commons.jar
	cp $(M2)/org/ow2/asm/asm-tree/$(ASM)/asm-tree-$(ASM).jar $(1)/asm-tree.jar
endef

copy: build
	$(call copy_to,$(SMTLIB))
	$(call copy_to,$(OPENJML))
	@echo "Copied JaCoCo $(VERSION) (with core and ASM $(ASM)) to SMTTests and OpenJMLTest"
