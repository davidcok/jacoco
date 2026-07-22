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
import static org.jacoco.core.test.validation.targets.Stubs.i1;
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
		deadSwitchDefault();
		deadSwitchCase();
		deadSwitchMultipleCases();
		deadSwitchCaseWithFallThrough();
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

	/**
	 * Switch with dead default case. {@code i1()} always returns 1 so the
	 * default arm is never taken. The filter suppresses the default branch,
	 * leaving only the live case-1 branch (1 replacement branch, below JaCoCo's
	 * 2-branch threshold → no branch counter).
	 */
	private static void deadSwitchDefault() {
		switch (i1()) { // assertFullyCovered()
		case 1:
			nop(); // assertFullyCovered()
			break;
		default:
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		}
	}

	/**
	 * Switch with dead case 0. {@code i1()} always returns 1 so case 0 is never
	 * taken. The filter suppresses case 0, leaving the live default and case-1
	 * branches. Default is never taken (1 missed) and case 1 is always taken (1
	 * covered), producing a 1-missed/1-covered branch counter.
	 */
	private static void deadSwitchCase() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		}
	}

	/**
	 * Switch with two dead non-default cases and one live case. {@code i1()}
	 * always returns 1 so cases 0 and 2 are never taken. Both are suppressed in
	 * a single combined replacement, leaving the live default (never taken, 1
	 * missed) and case-1 (always taken, 1 covered) branches.
	 */
	private static void deadSwitchMultipleCases() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		case 2:
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
			break;
		}
	}

	/**
	 * Switch with a dead case that falls through into a live case. {@code i1()}
	 * always returns 1 so case 0 is never taken. The marker is in case 0; case
	 * 0 has no {@code break}, so control falls through to case 1. The filter
	 * must stop ignoring at the case-1 label so that {@code nop()} is not
	 * incorrectly suppressed. The switch line retains 2 replacement branches
	 * (default missed, case-1 covered).
	 */
	private static void deadSwitchCaseWithFallThrough() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			ex(); // assertNotCovered()
			jacocoNeverExecuted(); // assertEmpty()
		case 1:
			nop(); // assertFullyCovered()
			break;
		}
	}

}
