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
		deadOrElseBlock();
		deadAndElseBlock();
		deadAndThenBlockFT();
		deadAndThenBlockTF();
		deadSwitchDefault();
		deadSwitchDefaultFirst();
		deadSwitchCase();
		deadSwitchMultipleCases();
		deadSwitchCaseWithFallThrough();
		deadSwitchCaseLast();
		deadSwitchLookup();
		deadLoopBody();
		markerAtMethodStart();
		markerMisplaced();
		deadCatchBlock();
		deadMultiCatchBlock();
	}

	/**
	 * The dead block is the fall-through of {@code if (f())}. The marker is
	 * first; everything from it to the end of the block is suppressed. The
	 * filter reduces the if-statement to 1 replacement branch (below JaCoCo's
	 * 2-branch threshold), so the if-statement reports no branch counter.
	 */
	private static void deadIfBlock() {
		if (f()) { // assertFullyCovered()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Same as {@link #deadIfBlock()} but the dead block also contains an
	 * explicit {@code throw} after the marker.
	 */
	private static void deadIfBlockWithExplicitThrow() {
		if (f()) { // assertFullyCovered()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			throw new RuntimeException("unreachable"); // assertEmpty()
		}
	}

	/**
	 * The dead block is the else branch.
	 */
	private static void alwaysTakenIfBlock() {
		if (t()) { // assertFullyCovered()
			nop(); // assertFullyCovered()
		} else {
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * OR compound condition with dead then-block and no else.
	 */
	private static void deadOrBlock() {
		if (f() || f()) { // assertFullyCovered()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * OR compound condition with dead then-block and live else.
	 */
	private static void deadOrBlockWithLiveElse() {
		if (f() || f()) { // assertFullyCovered()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		} else {
			nop(); // assertFullyCovered()
		}
	}

	/**
	 * OR compound condition with live then-block and dead else-block.
	 * {@code t()} always returns true so the else is never taken. The first
	 * IFNE always jumps to the then block, leaving 1 missed branch (its
	 * fall-through) and 1 covered branch (its jump).
	 */
	private static void deadOrElseBlock() {
		if (t() || t()) { // assertPartlyCovered(1, 1)
			nop(); // assertFullyCovered()
		} else {
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * AND compound condition with dead else-block.
	 */
	private static void deadAndElseBlock() {
		if (t() && t()) { // assertFullyCovered()
			nop(); // assertFullyCovered()
		} else {
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * AND compound condition with dead then-block; first condition always false
	 * so second condition is never evaluated. The first IFEQ retains 2 branches
	 * (one untested), producing a 1-missed/1-covered branch counter.
	 */
	private static void deadAndThenBlockFT() {
		if (f() && t()) { // assertPartlyCovered(1, 1)
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * AND compound condition with dead then-block; first condition always true
	 * so second condition is always evaluated and always false. The first IFEQ
	 * retains 2 branches (jump untested), producing a 1-missed/1-covered branch
	 * counter.
	 */
	private static void deadAndThenBlockTF() {
		if (t() && f()) { // assertFullyCovered(1, 1)
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Switch with dead default case appearing after live cases in bytecode.
	 * {@code i1()} always returns 1 so the default arm is never taken.
	 */
	private static void deadSwitchDefault() {
		switch (i1()) { // assertFullyCovered()
		case 1:
			nop(); // assertFullyCovered()
			break;
		default:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Switch with dead default case appearing first in bytecode (default is
	 * written before the live case in source). {@code i1()} always returns 1.
	 */
	private static void deadSwitchDefaultFirst() {
		switch (i1()) { // assertFullyCovered()
		default:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		}
	}

	/**
	 * Switch with dead case 0. {@code i1()} always returns 1 so case 0 is never
	 * taken.
	 */
	private static void deadSwitchCase() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		}
	}

	/**
	 * Switch with two dead non-default cases and one live case.
	 */
	private static void deadSwitchMultipleCases() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		case 2:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		}
	}

	/**
	 * Switch with a dead case that falls through into a live case. The filter
	 * must stop ignoring at the case-1 label so that {@code nop()} is not
	 * incorrectly suppressed.
	 */
	private static void deadSwitchCaseWithFallThrough() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		case 1:
			nop(); // assertFullyCovered()
			break;
		}
	}

	/**
	 * Switch with a dead case that is last (no break, falls off end of switch).
	 * {@code i1()} always returns 1 so case 2 is never taken.
	 */
	private static void deadSwitchCaseLast() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 1:
			nop(); // assertFullyCovered()
			break;
		case 2:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Switch with sparse integer cases, forcing the compiler to emit
	 * LOOKUPSWITCH. {@code i1()} always returns 1 so cases 0 and 100 are dead.
	 */
	private static void deadSwitchLookup() {
		switch (i1()) { // assertFullyCovered(1, 1)
		case 0:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		case 1:
			nop(); // assertFullyCovered()
			break;
		case 100:
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
			break;
		}
	}

	/**
	 * Marker is first in a while-loop body that never executes. {@code f()}
	 * always returns false so the loop body is dead. {@code javac} compiles
	 * {@code while} as {@code GOTO L_cond; L_body: body; L_cond: condition;
	 * IFNE L_body}, so Phase 1 stops at the GOTO and sets {@code blockEndLabel}
	 * to the condition label, correctly bounding the suppressed range to the
	 * body only.
	 */
	private static void deadLoopBody() {
		while (f()) { // assertFullyCovered()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Marker is the very first instruction in a method body, not inside any if
	 * or switch. The backward scan finds no controlling branch; no branch
	 * replacement is made. Code from the marker to the terminal {@code RETURN}
	 * is suppressed via {@code findTerminal}.
	 */
	private static void markerAtMethodStart() {
		jacocoNeverExecuted(); // assertEmpty()
		nop(); // assertEmpty()
	}

	/**
	 * Catch block whose body is marked as dead code. {@code nop()} in the try
	 * block never throws, so the catch body never runs. Both the implicit
	 * exception store (the {@code catch} line) and the entire catch body are
	 * suppressed as EMPTY.
	 */
	private static void deadCatchBlock() {
		try {
			nop(); // assertFullyCovered()
		} catch (Throwable e) { // assertEmpty()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Catch block with multiple exception types (multi-catch) whose try body
	 * never throws. The filter must suppress from the implicit exception store
	 * through the end of the catch body, the same as a single-type catch.
	 */
	private static void deadMultiCatchBlock() {
		try {
			nop(); // assertFullyCovered()
		} catch (RuntimeException | Error e) { // assertEmpty()
			jacocoNeverExecuted(); // assertEmpty()
			ex(); // assertEmpty()
		}
	}

	/**
	 * Marker is not first in its enclosing region — {@code ex()} precedes it
	 * with no containing if or switch. A misplacement warning is issued and the
	 * filter does nothing; coverage is reported as-is. The method returns
	 * immediately via the always-taken {@code if (t())} so that {@code ex()}
	 * and the marker are unreachable at runtime without crashing.
	 */
	private static void markerMisplaced() {
		if (t()) { // assertFullyCovered(1, 1)
			return; // assertFullyCovered()
		}
		ex(); // assertNotCovered()
		jacocoNeverExecuted(); // assertNotCovered()
	}

}
