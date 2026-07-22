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

import static org.jacoco.core.test.validation.targets.Stubs.ex;
import static org.jacoco.core.test.validation.targets.Stubs.f;
import static org.jacoco.core.test.validation.targets.Stubs.nop;
import static org.jacoco.core.test.validation.targets.Stubs.t;

/**
 * This target exercises coverage suppression via the
 * {@code jacocoNeverExecuted()} dead-code marker.
 */
public class NeverExecutedTarget {

	/**
	 * Marker method: public static void no-arg recognized by
	 * {@code NeverExecutedFilter}. Its body is entirely suppressed.
	 */
	public static void jacocoNeverExecuted() { // assertEmpty()
	}

	public static void main(String[] args) {
		deadIfBlock();
		deadIfBlockWithExplicitThrow();
		alwaysTakenIfBlock();
		deadOrBlock();
		deadOrBlockWithLiveElse();
		deadAndElseBlock();
		deadAndThenBlockFT();
		deadAndThenBlockTF();
	}

	/**
	 * The dead block is the fall-through of {@code if (f())}. The filter
	 * reduces the if-statement to 1 replacement branch, which is below JaCoCo's
	 * 2-branch threshold, so the if-statement reports no branch counter (fully
	 * covered, no branch penalty).
	 */
	private static void deadIfBlock() {
		if (f()) { // assertFullyCovered()
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * Same as {@link #deadIfBlock()} but the dead block also contains an
	 * explicit {@code throw} after the marker. Everything from the marker
	 * through {@code ATHROW} is suppressed.
	 */
	private static void deadIfBlockWithExplicitThrow() {
		if (f()) { // assertFullyCovered()
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
			throw new RuntimeException("unreachable"); // assertEmpty()
		}
	}

	/**
	 * The dead block is the else branch. The filter locates the IFEQ via the
	 * else-block's label and suppresses its jump branch (branch 1), leaving
	 * only the live fall-through branch.
	 */
	private static void alwaysTakenIfBlock() {
		if (t()) { // assertFullyCovered()
			nop(); // assertFullyCovered()
		} else {
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * OR compound condition with dead then-block and no else. Two branches lead
	 * into the dead block: IFNE (a=true, jump) and IFEQ (b=true, fall-through).
	 * Both are suppressed, leaving no branch penalty on the if-line.
	 */
	private static void deadOrBlock() {
		if (f() || f()) { // assertFullyCovered()
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * OR compound condition with dead then-block and live else. Same two
	 * branches suppressed as in {@link #deadOrBlock()}. The live else executes
	 * on every run since {@code f()} always returns false.
	 */
	private static void deadOrBlockWithLiveElse() {
		if (f() || f()) { // assertFullyCovered()
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		} else {
			nop(); // assertFullyCovered()
		}
	}

	/**
	 * AND compound condition with dead else-block. Both IFEQ instructions jump
	 * to the dead else-block's label; the filter finds and suppresses both,
	 * leaving no branch penalty on the if-line.
	 */
	private static void deadAndElseBlock() {
		if (t() && t()) { // assertFullyCovered()
			nop(); // assertFullyCovered()
		} else {
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * AND compound condition with dead then-block; first condition always false
	 * so second condition is never evaluated. The filter suppresses the second
	 * IFEQ's dead fall-through branch. The first IFEQ retains 2 branches (one
	 * untested since {@code f()} never returns true), producing a
	 * 1-missed/1-covered branch counter. Instruction coverage is partly covered
	 * because the second condition's bytecode is unreachable.
	 */
	private static void deadAndThenBlockFT() {
		if (f() && t()) { // assertPartlyCovered(1, 1)
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * AND compound condition with dead then-block; first condition always true
	 * so second condition is always evaluated and always false. The filter
	 * suppresses the second IFEQ's dead fall-through branch. The first IFEQ
	 * retains 2 branches (jump untested since {@code t()} never returns false),
	 * producing a 1-missed/1-covered branch counter.
	 */
	private static void deadAndThenBlockTF() {
		if (t() && f()) { // assertFullyCovered(1, 1)
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

}
