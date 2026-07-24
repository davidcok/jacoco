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
package org.jacoco.core.test.validation.java5.targets;

import static org.jacoco.core.test.validation.targets.Stubs.nop;

/**
 * Validates that calls to JVM-terminating methods ({@code System.exit} and
 * {@code Runtime.halt}) in never-called methods are reported as
 * {@code NOT_COVERED}. A pre-call probe is inserted before each such call so
 * that when the call IS executed it is reported as {@code FULLY_COVERED}; that
 * case is exercised separately via a subprocess test.
 */
public class KnownTerminatorsTarget {

	public static void main(String[] args) {
		nop(); // assertFullyCovered()
	}

	/** {@code System.exit(0)} — never called. */
	private static void systemExitMethod() {
		System.exit(0); // assertNotCovered()
	} // assertEmpty()

	/** {@code Runtime.getRuntime().halt(0)} — never called. */
	private static void haltMethod() {
		Runtime.getRuntime().halt(0); // assertNotCovered()
	} // assertEmpty()

}
