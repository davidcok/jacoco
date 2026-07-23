/*******************************************************************************
 * Copyright (c) 2009, 2026 Mountainminds GmbH & Co. KG and Contributors
 * This program and the accompanying materials are made available under
 * the terms of the Eclipse Public License 2.0 which is available at
 * https://www.eclipse.org/legal/epl-2.0
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *    David Cok - initial API and implementation
 *
 *******************************************************************************/
package org.jacoco.core.test.validation.java5;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Optional;

import org.jacoco.core.analysis.Analyzer;
import org.jacoco.core.analysis.CoverageBuilder;
import org.jacoco.core.analysis.IClassCoverage;
import org.jacoco.core.analysis.IMethodCoverage;
import org.jacoco.core.test.validation.java5.targets.KnownTerminatorsSubprocessTarget;
import org.jacoco.core.tools.ExecFileLoader;
import org.junit.Assume;
import org.junit.Test;

/**
 * Verifies that a call to {@code System.exit()} is reported as
 * {@code FULLY_COVERED} when it is actually executed. Because the call
 * terminates the JVM, the target class is run in a subprocess under the JaCoCo
 * agent; the resulting exec file is then loaded and analysed by this test.
 */
public class KnownTerminatorsSubprocessTest {

	@Test
	public void system_exit_is_covered_when_executed() throws Exception {
		final Optional<String> agentJar = findAgentJar();
		Assume.assumeTrue(
				"JaCoCo agent JAR not available (run via org.jacoco.build)",
				agentJar.isPresent());

		final File execFile = File.createTempFile("jacoco-subprocess", ".exec");
		execFile.deleteOnExit();

		final String java = Paths
				.get(System.getProperty("java.home"), "bin", "java").toString();
		final String classpath = System.getProperty("java.class.path");
		final String agentArg = "-javaagent:" + agentJar.get() + "=destfile="
				+ execFile.getAbsolutePath();

		final ProcessBuilder pb = new ProcessBuilder(java, agentArg, "-cp",
				classpath, KnownTerminatorsSubprocessTarget.class.getName());
		pb.redirectErrorStream(true);
		final Process p = pb.start();
		p.getInputStream().transferTo(System.out);
		final int exitCode = p.waitFor();
		assertEquals("subprocess should exit via System.exit(0)", 0, exitCode);

		assertTrue("exec file should be written by the agent",
				execFile.length() > 0);

		final ExecFileLoader loader = new ExecFileLoader();
		loader.load(execFile);

		final CoverageBuilder coverageBuilder = new CoverageBuilder();
		final Analyzer analyzer = new Analyzer(loader.getExecutionDataStore(),
				coverageBuilder);
		final String targetName = KnownTerminatorsSubprocessTarget.class
				.getName();
		final String resourcePath = "/" + targetName.replace('.', '/')
				+ ".class";
		try (InputStream is = getClass().getResourceAsStream(resourcePath)) {
			analyzer.analyzeClass(is, targetName);
		}

		final IClassCoverage cls = coverageBuilder.getClasses().stream()
				.filter(c -> c.getName().replace('/', '.').equals(targetName))
				.findFirst().orElseThrow(() -> new AssertionError(
						"Target class not found in coverage data"));

		final IMethodCoverage main = cls.getMethods().stream()
				.filter(m -> "main".equals(m.getName())).findFirst()
				.orElseThrow(() -> new AssertionError(
						"main method not found in coverage data"));

		assertTrue(
				"System.exit(0) should be covered: expected covered "
						+ "instructions > 0 but got "
						+ main.getInstructionCounter().getCoveredCount(),
				main.getInstructionCounter().getCoveredCount() > 0);
	}

	/**
	 * Finds the JaCoCo agent JAR. Checks the {@code jacoco.agent.jar} system
	 * property first (set by Maven surefire in validation modules), then falls
	 * back to scanning this JVM's arguments (when running under the agent
	 * directly). Returns empty if no valid JAR is found.
	 */
	private static Optional<String> findAgentJar() {
		final String prop = System.getProperty("jacoco.agent.jar");
		if (prop != null && Files.isRegularFile(Paths.get(prop))) {
			return Optional.of(prop);
		}
		return ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
				.filter(arg -> arg.startsWith("-javaagent:"))
				.map(arg -> arg.substring("-javaagent:".length(),
						arg.contains("=") ? arg.indexOf('=') : arg.length()))
				.filter(path -> Files.isRegularFile(Paths.get(path)))
				.findFirst();
	}

}
