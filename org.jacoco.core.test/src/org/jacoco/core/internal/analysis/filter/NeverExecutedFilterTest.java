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
package org.jacoco.core.internal.analysis.filter;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jacoco.core.internal.instr.InstrSupport;
import org.junit.Test;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Unit tests for {@link NeverExecutedFilter}.
 */
public class NeverExecutedFilterTest extends FilterTestBase {

	private static final String MARKER = NeverExecutedFilter.MARKER_NAME;

	private final NeverExecutedFilter filter = new NeverExecutedFilter();

	/**
	 * The body of a {@code jacocoNeverExecuted()} method itself should be
	 * entirely ignored.
	 */
	@Test
	public void should_ignore_body_of_marker_method() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION,
				Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, MARKER, "()V", null,
				null);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertMethodIgnored(m);
		assertNoReplacedBranches();
	}

	/**
	 * A method named {@code jacocoNeverExecuted} that is not public static
	 * should not have its body suppressed (treated as a regular method).
	 */
	@Test
	public void should_not_ignore_non_public_static_marker_method() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				MARKER, "()V", null, null);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m);
		assertNoReplacedBranches();
	}

	/**
	 * Marker is first in the dead block; no trailing dead code between it and
	 * the block-ending label:
	 *
	 * <pre>
	 * if (x == null) {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_suppress_branch_and_ignore_to_end_when_marker_is_first() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Ljava/lang/Object;)V", null, null);

		m.visitVarInsn(Opcodes.ALOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNONNULL, afterLabel);
		final AbstractInsnNode branch = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 1)));
	}

	/**
	 * Marker is first; dead block ends at an explicit ATHROW:
	 *
	 * <pre>
	 * if (!ok) {
	 * 	jacocoNeverExecuted();
	 * 	buildAndThrow(computeMsg());
	 * 	throw new AssertionError("unreachable");
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_suppress_branch_and_ignore_to_athrow() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Z)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNE, afterLabel);
		final AbstractInsnNode branch = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitTypeInsn(Opcodes.NEW, "java/lang/AssertionError");
		m.visitInsn(Opcodes.DUP);
		m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/AssertionError",
				"<init>", "()V", false);
		m.visitInsn(Opcodes.ATHROW);
		final AbstractInsnNode athrow = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, athrow));
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 1)));
	}

	/**
	 * Marker is first; additional dead instructions follow before the
	 * block-ending label:
	 *
	 * <pre>
	 * if (bad) {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	int unused = compute(); // dead code after marker
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_ignore_trailing_dead_code_before_label() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Z)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);
		final AbstractInsnNode branch = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "compute", "()I", false);
		m.visitInsn(Opcodes.POP);
		final AbstractInsnNode pop = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, pop));
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 1)));
	}

	/**
	 * No preceding branch: the marker appears in unconditionally dead code.
	 * Only dead-code suppression applies; no branch replacement.
	 *
	 * <pre>
	 * void foo() {
	 * 	jacocoNeverExecuted();
	 * 	alwaysThrows();
	 * }
	 * </pre>
	 */
	@Test
	public void should_ignore_to_terminal_when_no_preceding_branch() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "()V", null, null);

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "alwaysThrows", "()V",
				false);
		m.visitInsn(Opcodes.RETURN);
		final AbstractInsnNode ret = m.instructions.getLast();

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, ret));
		assertNoReplacedBranches();
	}

	/**
	 * Else-branch pattern: the dead block is the else block:
	 *
	 * <pre>
	 * if (good) {
	 * 	doSomething();
	 * } else {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_branch_in_else_pattern() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Z)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label elseLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, elseLabel);
		final AbstractInsnNode branch = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		final Label endLabel = new Label();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(elseLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		// branch 0 (fall-through to live then-block) kept; branch 1 (jump to
		// dead else) removed
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 0)));
	}

	/**
	 * OR compound condition, dead then-block (no else):
	 *
	 * <pre>
	 * if (a || b) {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_suppress_both_branches_for_or_in_simple_if() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label deadLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNE, deadLabel);
		final AbstractInsnNode ifne = m.instructions.getLast();

		m.visitVarInsn(Opcodes.ILOAD, 2);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);
		final AbstractInsnNode ifeq = m.instructions.getLast();

		m.visitLabel(deadLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		// IFNE: dead = branch 1 (jump), live = branch 0 (fall-through)
		expected.put(ifne,
				Collections.singletonList(new Replacement(0, ifne, 0)));
		// IFEQ: dead = branch 0 (fall-through), live = branch 1 (jump)
		expected.put(ifeq,
				Collections.singletonList(new Replacement(0, ifeq, 1)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * OR compound condition, dead then-block, live else-block:
	 *
	 * <pre>
	 * if (a || b) {
	 * 	jacocoNeverExecuted();
	 * } else {
	 * 	doSomething();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_both_branches_for_or_with_dead_then_and_live_else() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label deadLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNE, deadLabel);
		final AbstractInsnNode ifne = m.instructions.getLast();

		m.visitVarInsn(Opcodes.ILOAD, 2);
		final Label liveLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, liveLabel);
		final AbstractInsnNode ifeq = m.instructions.getLast();

		m.visitLabel(deadLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		final Label endLabel = new Label();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode gotoInsn = m.instructions.getLast();

		m.visitLabel(liveLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, gotoInsn));
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		expected.put(ifne,
				Collections.singletonList(new Replacement(0, ifne, 0)));
		expected.put(ifeq,
				Collections.singletonList(new Replacement(0, ifeq, 1)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * OR compound condition, live then-block, dead else-block:
	 *
	 * <pre>
	 * if (a || b) {
	 * 	doSomething();
	 * } else {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 *
	 * The dead branch into the else is IFEQ branch 1 (jump to else when b is
	 * false); live is branch 0 (fall-through to then when b is true).
	 */
	@Test
	public void should_suppress_branch_for_or_with_live_then_and_dead_else() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label thenLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNE, thenLabel);
		final AbstractInsnNode ifne = m.instructions.getLast();

		m.visitVarInsn(Opcodes.ILOAD, 2);
		final Label elseLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, elseLabel);
		final AbstractInsnNode ifeq = m.instructions.getLast();

		m.visitLabel(thenLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		final Label endLabel = new Label();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(elseLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		// Only IFEQ is replaced: dead branch 1 (jump to else) removed, live
		// branch 0 (fall-through to then) kept. IFNE is not touched.
		assertReplacedBranches(m, ifeq,
				Collections.singletonList(new Replacement(0, ifeq, 0)));
	}

	/**
	 * AND compound condition, dead else-block:
	 *
	 * <pre>
	 * if (a && b) {
	 * 	doSomething();
	 * } else {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_all_branches_for_and_in_else() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label elseLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, elseLabel);
		final AbstractInsnNode ifeq1 = m.instructions.getLast();

		m.visitVarInsn(Opcodes.ILOAD, 2);
		m.visitJumpInsn(Opcodes.IFEQ, elseLabel);
		final AbstractInsnNode ifeq2 = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		final Label endLabel = new Label();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(elseLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		// both IFEQs: dead = branch 1 (jump to else), live = branch 0
		expected.put(ifeq1,
				Collections.singletonList(new Replacement(0, ifeq1, 0)));
		expected.put(ifeq2,
				Collections.singletonList(new Replacement(0, ifeq2, 0)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * AND compound condition, dead then-block; first condition always false so
	 * second is never evaluated. Phase 1 stops immediately at the second IFEQ
	 * (which falls through to the dead then-block); the fallback applies that
	 * IFEQ's fall-through branch as dead. The first IFEQ is not touched.
	 *
	 * <pre>
	 * if (f() && t()) {
	 * 	jacocoNeverExecuted();
	 * 	ex();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_second_branch_for_and_dead_then_ft() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);
		// ifeq1 not captured — not expected to be replaced

		m.visitVarInsn(Opcodes.ILOAD, 2);
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);
		final AbstractInsnNode ifeq2 = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "ex", "()V", false);
		final AbstractInsnNode ex = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, ex));
		// ifeq2 fall-through (branch 0) is dead; jump (branch 1) is live
		assertReplacedBranches(m, ifeq2,
				Collections.singletonList(new Replacement(0, ifeq2, 1)));
	}

	/**
	 * AND compound condition, dead then-block; first condition always true so
	 * second is always evaluated and always false.
	 *
	 * <pre>
	 * if (t() && f()) {
	 * 	jacocoNeverExecuted();
	 * 	ex();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_second_branch_for_and_dead_then_tf() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(ZZ)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);

		m.visitVarInsn(Opcodes.ILOAD, 2);
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);
		final AbstractInsnNode ifeq2 = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "ex", "()V", false);
		final AbstractInsnNode ex = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, ex));
		assertReplacedBranches(m, ifeq2,
				Collections.singletonList(new Replacement(0, ifeq2, 1)));
	}

	/**
	 * Switch with dead default case:
	 *
	 * <pre>
	 * switch (x) {
	 * case 1:
	 * 	doSomething();
	 * 	break;
	 * default:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_default_branch_for_dead_switch_default() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(I)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label case1Label = new Label();
		final Label defaultLabel = new Label();
		final Label endLabel = new Label();
		m.visitTableSwitchInsn(1, 1, defaultLabel, case1Label);
		final AbstractInsnNode switchInsn = m.instructions.getLast();

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(defaultLabel);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, neverReturns));
		// 1 replacement branch: covered if switchInsn.branch[1] (case 1) is
		// covered (branch 0 = dflt is suppressed)
		assertReplacedBranches(m, switchInsn,
				Collections.singletonList(new Replacement(0, switchInsn, 1)));
	}

	/**
	 * Switch with dead non-default case:
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	break;
	 * case 1:
	 * 	doSomething();
	 * 	break;
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_case_branch_for_dead_switch_case() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(I)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label case0Label = new Label();
		final Label case1Label = new Label();
		final Label endLabel = new Label();
		m.visitTableSwitchInsn(0, 1, endLabel, case0Label, case1Label);
		final AbstractInsnNode switchInsn = m.instructions.getLast();

		m.visitLabel(case0Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode gotoInsn = m.instructions.getLast();

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, gotoInsn));
		// 2 replacement branches: dflt (branch 0) and case 1 (branch 2);
		// case 0 (branch 1) is suppressed
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		expected.put(switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * Switch with dead non-default case using LOOKUPSWITCH (sparse values):
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	break;
	 * case 100:
	 * 	doSomething();
	 * 	break;
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_case_branch_for_dead_lookupswitch_case() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(I)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label case0Label = new Label();
		final Label case100Label = new Label();
		final Label endLabel = new Label();
		m.visitLookupSwitchInsn(endLabel, new int[] { 0, 100 },
				new Label[] { case0Label, case100Label });
		final AbstractInsnNode switchInsn = m.instructions.getLast();

		m.visitLabel(case0Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode gotoInsn = m.instructions.getLast();

		m.visitLabel(case100Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, gotoInsn));
		// dflt (branch 0) and case 100 (branch 2) live; case 0 (branch 1) dead
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		expected.put(switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * Switch with two dead non-default cases, each marked separately:
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	break;
	 * case 1:
	 * 	doSomething();
	 * 	break;
	 * case 2:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	break;
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_multiple_dead_cases_in_same_switch() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(I)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label case0Label = new Label();
		final Label case1Label = new Label();
		final Label case2Label = new Label();
		final Label endLabel = new Label();
		m.visitTableSwitchInsn(0, 2, endLabel, case0Label, case1Label,
				case2Label);
		final AbstractInsnNode switchInsn = m.instructions.getLast();

		m.visitLabel(case0Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker0 = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode goto0 = m.instructions.getLast();

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(case2Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker2 = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode goto2 = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker0, goto0), new Range(marker2, goto2));
		// cases 0 (branch 1) and 2 (branch 3) suppressed; dflt (0) and case 1
		// (branch 2) kept as replacement branches 0 and 1
		assertReplacedBranches(m, switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
	}

	/**
	 * Dead switch case with fall-through into a live case:
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * 	// no break — fall through
	 * case 1:
	 * 	doSomething(); // must NOT be ignored
	 * 	break;
	 * }
	 * </pre>
	 */
	@Test
	public void should_stop_ignore_at_live_case_label_on_fall_through() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(I)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label case0Label = new Label();
		final Label case1Label = new Label();
		final Label endLabel = new Label();
		m.visitTableSwitchInsn(0, 1, endLabel, case0Label, case1Label);
		final AbstractInsnNode switchInsn = m.instructions.getLast();

		m.visitLabel(case0Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();
		// no GOTO here — fall through to case1

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		// marker and neverReturns are ignored; doSomething is NOT ignored
		assertIgnored(m, new Range(marker, neverReturns));
		// case 0 (branch 1) suppressed; dflt (0) and case 1 (branch 2) kept
		assertReplacedBranches(m, switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
	}

	/**
	 * Misplaced marker: real code before it in the dead block. A warning is
	 * issued and the marker is otherwise ignored entirely — no dead-code
	 * suppression and no branch replacement.
	 *
	 * <pre>
	 * if (bad) {
	 * 	neverReturns(); // before marker — misplaced
	 * 	jacocoNeverExecuted();
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_do_nothing_when_marker_is_misplaced() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Z)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, afterLabel);

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m);
		assertNoReplacedBranches();
	}

	/**
	 * Marker is first in a catch block that catches multiple exception types
	 * (multi-catch). In bytecode, each alternative type produces a separate
	 * {@code TryCatchBlockNode} entry pointing to the same handler label, but the
	 * handler itself still has a single ASTORE. The filter must recognise the
	 * handler label regardless of which entry it finds first.
	 *
	 * <pre>
	 * try {
	 * 	normalMethod();
	 * } catch (RuntimeException | Error e) {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_multi_catch_block_from_astore_to_end() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "()V", null, null);

		final Label tryStart = new Label();
		final Label tryEnd = new Label();
		final Label handler = new Label();
		final Label afterCatch = new Label();

		m.visitTryCatchBlock(tryStart, tryEnd, handler,
				"java/lang/RuntimeException");
		m.visitTryCatchBlock(tryStart, tryEnd, handler, "java/lang/Error");

		m.visitLabel(tryStart);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "normalMethod", "()V",
				false);
		m.visitLabel(tryEnd);
		m.visitJumpInsn(Opcodes.GOTO, afterCatch);

		m.visitLabel(handler);
		m.visitVarInsn(Opcodes.ASTORE, 1);
		final AbstractInsnNode astore = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(afterCatch);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(astore, neverReturns));
		assertNoReplacedBranches();
	}

	/**
	 * A regular method with no marker call is not filtered at all.
	 */
	@Test
	public void should_not_filter_regular_method() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"regular", "()V", null, null);
		m.visitInsn(Opcodes.NOP);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m);
		assertNoReplacedBranches();
	}

	/**
	 * Marker is first in a catch block whose try body never throws. The
	 * implicit exception store (ASTORE, i.e., the {@code catch} line) through
	 * the end of the catch body should be suppressed. No branch replacement
	 * occurs because catch-block entry is controlled by the exception table,
	 * not a conditional jump.
	 *
	 * <pre>
	 * try {
	 * 	normalMethod();
	 * } catch (Throwable e) {
	 * 	jacocoNeverExecuted();
	 * 	neverReturns();
	 * }
	 * </pre>
	 */
	@Test
	public void should_suppress_catch_block_from_astore_to_end() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "()V", null, null);

		final Label tryStart = new Label();
		final Label tryEnd = new Label();
		final Label handler = new Label();
		final Label afterCatch = new Label();

		m.visitTryCatchBlock(tryStart, tryEnd, handler, "java/lang/Throwable");

		m.visitLabel(tryStart);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "normalMethod", "()V",
				false);
		m.visitLabel(tryEnd);
		m.visitJumpInsn(Opcodes.GOTO, afterCatch);

		m.visitLabel(handler);
		m.visitVarInsn(Opcodes.ASTORE, 1);
		final AbstractInsnNode astore = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		final AbstractInsnNode neverReturns = m.instructions.getLast();

		m.visitLabel(afterCatch);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(astore, neverReturns));
		assertNoReplacedBranches();
	}

}
