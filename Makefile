VERSION := $(shell grep -m1 '<version>' org.jacoco.build/pom.xml | sed 's/.*<version>//;s/<.*//')

SMTLIB  := $(HOME)/projects/jSMTLIB/SMTTests/jacoco/lib
OPENJML := $(HOME)/projects/OpenJML21/OpenJML/OpenJMLTest/jacoco/lib

build:
	cd org.jacoco.build; ../mvnw clean verify

copy: build
	rm -f $(SMTLIB)/jacocoant.jar \
	      $(SMTLIB)/org.jacoco.agent-*.jar $(SMTLIB)/org.jacoco.ant-*.jar \
	      $(SMTLIB)/org.jacoco.core-*.jar  $(SMTLIB)/org.jacoco.report-*.jar
	cp org.jacoco.agent/target/classes/jacocoagent.jar $(SMTLIB)/jacocoagent.jar
	cp org.jacoco.cli/target/org.jacoco.cli-$(VERSION)-nodeps.jar $(SMTLIB)/jacococli.jar
	rm -f $(OPENJML)/jacocoant.jar \
	      $(OPENJML)/org.jacoco.agent-*.jar $(OPENJML)/org.jacoco.ant-*.jar \
	      $(OPENJML)/org.jacoco.core-*.jar  $(OPENJML)/org.jacoco.report-*.jar
	cp org.jacoco.agent/target/classes/jacocoagent.jar $(OPENJML)/jacocoagent.jar
	cp org.jacoco.cli/target/org.jacoco.cli-$(VERSION)-nodeps.jar $(OPENJML)/jacococli.jar
	@echo "Copied JaCoCo $(VERSION) to SMTTests and OpenJMLTest"
