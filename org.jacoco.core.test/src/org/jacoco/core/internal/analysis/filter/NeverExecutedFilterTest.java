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
	 * Dead block is the fall-through of an if-statement with no explicit
	 * terminal before the block-ending label:
	 *
	 * <pre>
	 * if (x == null) {
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * }
	 * return;
	 * </pre>
	 */
	@Test
	public void should_suppress_branch_and_ignore_marker_when_no_trailing_dead_code() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Ljava/lang/Object;)V", null, null);

		m.visitVarInsn(Opcodes.ALOAD, 1);
		final Label afterLabel = new Label();
		m.visitJumpInsn(Opcodes.IFNONNULL, afterLabel);
		final AbstractInsnNode branch = m.instructions.getLast();

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		// marker is the only instruction ignored (label follows immediately)
		assertIgnored(m, new Range(marker, marker));
		// branch 1 (jump, skips dead block) is kept; branch 0 (fall-through)
		// removed
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 1)));
	}

	/**
	 * Dead block has additional dead instructions after the marker and an
	 * explicit ATHROW before the block-ending label:
	 *
	 * <pre>
	 * if (!ok) {
	 * 	buildAndThrow(computeMsg());
	 * 	jacocoNeverExecuted();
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

		m.visitTypeInsn(Opcodes.NEW, "java/lang/AssertionError");
		m.visitInsn(Opcodes.DUP);
		m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/AssertionError",
				"<init>", "()V", false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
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
	 * Dead block has additional dead instructions after the marker before the
	 * block-ending label (but no terminal opcode in the dead block):
	 *
	 * <pre>
	 * if (bad) {
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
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

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "compute", "()I", false);
		final AbstractInsnNode compute = m.instructions.getLast();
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
	 * 	alwaysThrows();
	 * 	jacocoNeverExecuted();
	 * }
	 * </pre>
	 */
	@Test
	public void should_ignore_to_terminal_when_no_preceding_branch() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "()V", null, null);

		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "alwaysThrows", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		m.visitInsn(Opcodes.RETURN);
		final AbstractInsnNode ret = m.instructions.getLast();

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, ret));
		assertNoReplacedBranches();
	}

	/**
	 * Else-branch pattern: the dead block is the else block and the live block
	 * is the then block. The GOTO at the end of the then block is transparent
	 * to the backward scan; the filter locates the IFEQ and suppresses its jump
	 * branch (branch 1):
	 *
	 * <pre>
	 * if (good) {
	 * 	doSomething();
	 * } else {
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		// marker is the only instruction ignored (endLabel follows immediately)
		assertIgnored(m, new Range(marker, marker));
		// branch 0 (fall-through to live then-block) is kept; branch 1 (jump
		// to dead else) removed
		assertReplacedBranches(m, branch,
				Collections.singletonList(new Replacement(0, branch, 0)));
	}

	/**
	 * OR compound condition, dead then-block (no else):
	 *
	 * <pre>
	 * if (a || b) {
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * }
	 * return;
	 * </pre>
	 *
	 * Two branches lead into the dead block: IFNE (branch 1 = jump when a is
	 * true) and IFEQ (branch 0 = fall-through when b is true). Both are
	 * suppressed.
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();

		m.visitLabel(afterLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, marker));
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
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * } else {
	 * 	doSomething();
	 * }
	 * </pre>
	 *
	 * Same two dead branches as above. The dead block ends at the GOTO that
	 * closes the then-block, so both the marker and GOTO are ignored.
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

		// marker and the GOTO closing the dead then-block are both ignored
		assertIgnored(m, new Range(marker, gotoInsn));
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		expected.put(ifne,
				Collections.singletonList(new Replacement(0, ifne, 0)));
		expected.put(ifeq,
				Collections.singletonList(new Replacement(0, ifeq, 1)));
		assertReplacedBranches(m, expected);
	}

	/**
	 * AND compound condition, dead else-block: all conditionals that jump to
	 * the else label are found and suppressed:
	 *
	 * <pre>
	 * if (a && b) {
	 * 	doSomething();
	 * } else {
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, marker));
		final Map<AbstractInsnNode, List<Replacement>> expected = new HashMap<AbstractInsnNode, List<Replacement>>();
		// both IFEQs: dead = branch 1 (jump to else), live = branch 0
		expected.put(ifeq1,
				Collections.singletonList(new Replacement(0, ifeq1, 0)));
		expected.put(ifeq2,
				Collections.singletonList(new Replacement(0, ifeq2, 0)));
		assertReplacedBranches(m, expected);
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
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * }
	 * </pre>
	 *
	 * The default branch is suppressed; the live case-1 branch is kept as a
	 * single replacement branch (below the 2-branch threshold).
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, marker));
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
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * 	break;
	 * case 1:
	 * 	doSomething();
	 * 	break;
	 * }
	 * </pre>
	 *
	 * Case 0 is suppressed; the live default and case-1 branches are kept as
	 * two replacement branches.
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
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
	 * Switch with two dead non-default cases, each marked separately. Both dead
	 * case labels must be suppressed in one combined replacement — the second
	 * marker must not overwrite the first:
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * 	break;
	 * case 1:
	 * 	doSomething();
	 * 	break;
	 * case 2:
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * 	break;
	 * }
	 * </pre>
	 *
	 * Only case 1 and the implicit default are live; cases 0 and 2 are both
	 * suppressed in a single combined {@code replaceBranches} call.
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker0 = m.instructions.getLast();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode goto0 = m.instructions.getLast();

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(case2Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker2 = m.instructions.getLast();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);
		final AbstractInsnNode goto2 = m.instructions.getLast();

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		// both dead blocks are ignored
		assertIgnored(m, new Range(marker0, goto0), new Range(marker2, goto2));
		// cases 0 (branch 1) and 2 (branch 3) suppressed; dflt (0) and case 1
		// (branch 2) kept as replacement branches 0 and 1
		assertReplacedBranches(m, switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
	}

	/**
	 * Dead switch case with fall-through into a live case. The ignored range
	 * must stop at the live case's label so that the live case's code is not
	 * suppressed:
	 *
	 * <pre>
	 * switch (x) {
	 * case 0:
	 * 	neverReturns();
	 * 	jacocoNeverExecuted();
	 * 	// fall through — no break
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
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "neverReturns", "()V",
				false);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Bar", MARKER, "()V", false);
		final AbstractInsnNode marker = m.instructions.getLast();
		// no GOTO here — fall through to case1

		m.visitLabel(case1Label);
		m.visitMethodInsn(Opcodes.INVOKESTATIC, "Foo", "doSomething", "()V",
				false);
		final AbstractInsnNode doSomething = m.instructions.getLast();
		m.visitJumpInsn(Opcodes.GOTO, endLabel);

		m.visitLabel(endLabel);
		m.visitInsn(Opcodes.RETURN);

		filter.filter(m, context, output);

		// only the marker itself is ignored; doSomething is NOT ignored
		assertIgnored(m, new Range(marker, marker));
		// case 0 (branch 1) suppressed; dflt (0) and case 1 (branch 2) kept
		assertReplacedBranches(m, switchInsn,
				java.util.Arrays.asList(new Replacement(0, switchInsn, 0),
						new Replacement(1, switchInsn, 2)));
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

}
