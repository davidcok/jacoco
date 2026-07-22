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
	 * A GOTO between the branch and the dead block (else-branch pattern) stops
	 * the backward scan. Only dead-code suppression applies; the branch is not
	 * replaced.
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
	public void should_not_suppress_branch_when_goto_intervenes() {
		final MethodNode m = new MethodNode(InstrSupport.ASM_API_VERSION, 0,
				"example", "(Z)V", null, null);

		m.visitVarInsn(Opcodes.ILOAD, 1);
		final Label elseLabel = new Label();
		m.visitJumpInsn(Opcodes.IFEQ, elseLabel);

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
		final AbstractInsnNode ret = m.instructions.getLast();

		filter.filter(m, context, output);

		assertIgnored(m, new Range(marker, ret));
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

}
