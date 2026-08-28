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
 * Validates coverage of JVM-terminating method calls ({@code System.exit} and
 * {@code Runtime.halt}). The implicit {@code return} at the closing brace of a
 * method that ends with a known terminator is suppressed (shown as
 * {@code EMPTY}), as is a straight-line "construct an exception and throw it"
 * tail with nothing reachable after it (the shape produced by inlining Kotlin's
 * {@code kotlin.system.exitProcess} at its call site). An explicit
 * {@code return;} inside a branch is left as {@code NOT_COVERED}, because it is
 * visible code the user wrote.
 */
public class KnownTerminatorsTarget {

	public static void main(String[] args) {
		nop(); // assertFullyCovered()
		withExplicitReturn(false);
	}

	/** Implicit return (closing brace) after {@code System.exit} — EMPTY. */
	private static void systemExitMethod() {
		System.exit(0); // assertNotCovered()
	} // assertEmpty()

	/** Implicit return (closing brace) after {@code Runtime.halt} — EMPTY. */
	private static void haltMethod() {
		Runtime.getRuntime().halt(0); // assertNotCovered()
	} // assertEmpty()

	/**
	 * A straight-line "construct an exception and throw it" tail after a
	 * terminator, with nothing reachable after it — the shape
	 * {@code kotlin.system.exitProcess} (an {@code inline} function whose body
	 * is exactly {@code System.exit(status); throw RuntimeException(...)})
	 * leaves behind once spliced into its caller. The entire throw sequence
	 * must be EMPTY, not NOT_COVERED, same as the implicit-return case above.
	 */
	private static void systemExitThenThrow() {
		System.exit(0); // assertNotCovered()
		throw new RuntimeException("unreachable"); // assertEmpty()
	}

	/**
	 * Explicit {@code return;} inside an {@code if} block after
	 * {@code System.exit}: must stay {@code NOT_COVERED}, not EMPTY, because it
	 * is reachable from the non-exit path in different control flow.
	 */
	private static void withExplicitReturn(boolean b) {
		if (b) { // assertFullyCovered(1, 1)
			System.exit(0); // assertNotCovered()
			return; // assertNotCovered()
		}
		nop(); // assertFullyCovered()
	} // assertFullyCovered()

}
