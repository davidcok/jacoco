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

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Filters coverage for blocks intentionally marked as unreachable dead code.
 *
 * <p>
 * When a call that never returns is immediately followed by a call to a public
 * static no-arg void method named {@code jacocoNeverExecuted} (in any class),
 * this filter performs three actions:
 * <ol>
 * <li><b>Body suppression:</b> ignores the body of any method named
 * {@code jacocoNeverExecuted} itself, since it is designed never to be
 * called.</li>
 * <li><b>Dead-code suppression:</b> ignores the {@code jacocoNeverExecuted}
 * call and all subsequent instructions up to the end of the enclosing
 * block.</li>
 * <li><b>Branch suppression:</b> if the dead block is the fall-through of an
 * immediately preceding conditional jump, reduces that jump's branch count by
 * one so the unreachable branch is not penalized in branch-coverage
 * metrics.</li>
 * </ol>
 *
 * <p>
 * Typical usage:
 *
 * <pre>
 * if (unexpectedCondition) {
 * 	helper.reportAndThrow(msg); // never returns
 * 	jacocoNeverExecuted(); // suppresses dead code from here onward
 * }
 * </pre>
 *
 * <p>
 * Note: branch suppression (item 3) applies only when the dead block is the
 * fall-through of the immediately preceding conditional jump. Else-branch
 * patterns (where a {@code GOTO} precedes the dead block in the backward scan)
 * are not suppressed.
 */
final class NeverExecutedFilter implements IFilter {

	static final String MARKER_NAME = "jacocoNeverExecuted";
	private static final String MARKER_DESC = "()V";

	public void filter(final MethodNode methodNode,
			final IFilterContext context, final IFilterOutput output) {
		// (1) ignore the body of the marker method itself
		if (MARKER_NAME.equals(methodNode.name)
				&& MARKER_DESC.equals(methodNode.desc)
				&& (methodNode.access & (Opcodes.ACC_PUBLIC
						| Opcodes.ACC_STATIC)) == (Opcodes.ACC_PUBLIC
								| Opcodes.ACC_STATIC)) {
			output.ignore(methodNode.instructions.getFirst(),
					methodNode.instructions.getLast());
			return;
		}

		// (2) and (3): find marker calls within other methods
		for (final AbstractInsnNode i : methodNode.instructions) {
			if (isMarkerCall(i)) {
				applyFilter(i, output);
			}
		}
	}

	private static boolean isMarkerCall(final AbstractInsnNode i) {
		if (i.getOpcode() != Opcodes.INVOKESTATIC) {
			return false;
		}
		final MethodInsnNode m = (MethodInsnNode) i;
		return MARKER_NAME.equals(m.name) && MARKER_DESC.equals(m.desc);
	}

	private static void applyFilter(final AbstractInsnNode marker,
			final IFilterOutput output) {
		final AbstractInsnNode branch = findPrecedingBranch(marker);

		final AbstractInsnNode blockEnd;
		if (branch != null) {
			// (3) suppress the dead branch
			final Replacements replacements = new Replacements();
			replacements.add(((JumpInsnNode) branch).label, branch, 1);
			output.replaceBranches(branch, replacements);
			// (2) ignore from marker to block-ending label (exclusive)
			blockEnd = findBlockEnd(marker, ((JumpInsnNode) branch).label);
		} else {
			// no preceding branch: dead block ends at a terminal opcode
			blockEnd = findTerminal(marker);
		}

		if (blockEnd != null) {
			output.ignore(marker, blockEnd);
		}
	}

	/**
	 * Walks backward from {@code from} to find the nearest preceding
	 * conditional branch. Returns {@code null} if a {@code GOTO} or terminal
	 * opcode is encountered first (indicating the dead block is not a simple
	 * fall-through of an if-statement).
	 */
	private static AbstractInsnNode findPrecedingBranch(
			final AbstractInsnNode from) {
		AbstractInsnNode i = from.getPrevious();
		while (i != null) {
			final int type = i.getType();
			if (type == AbstractInsnNode.FRAME || type == AbstractInsnNode.LABEL
					|| type == AbstractInsnNode.LINE) {
				i = i.getPrevious();
				continue;
			}
			switch (i.getOpcode()) {
			case Opcodes.IFEQ:
			case Opcodes.IFNE:
			case Opcodes.IFLT:
			case Opcodes.IFGE:
			case Opcodes.IFGT:
			case Opcodes.IFLE:
			case Opcodes.IF_ICMPEQ:
			case Opcodes.IF_ICMPNE:
			case Opcodes.IF_ICMPLT:
			case Opcodes.IF_ICMPGE:
			case Opcodes.IF_ICMPGT:
			case Opcodes.IF_ICMPLE:
			case Opcodes.IF_ACMPEQ:
			case Opcodes.IF_ACMPNE:
			case Opcodes.IFNULL:
			case Opcodes.IFNONNULL:
				return i;
			case Opcodes.GOTO:
			case Opcodes.RETURN:
			case Opcodes.IRETURN:
			case Opcodes.LRETURN:
			case Opcodes.FRETURN:
			case Opcodes.DRETURN:
			case Opcodes.ARETURN:
			case Opcodes.ATHROW:
				return null;
			default:
				i = i.getPrevious();
			}
		}
		return null;
	}

	/**
	 * Walks forward from {@code marker} to find the last instruction of the
	 * dead block. Stops at {@code blockEndLabel} (the jump target of the
	 * preceding branch, marking the start of live code) or at a terminal
	 * opcode, whichever comes first. Returns the last real instruction at or
	 * before that boundary.
	 */
	private static AbstractInsnNode findBlockEnd(final AbstractInsnNode marker,
			final AbstractInsnNode blockEndLabel) {
		AbstractInsnNode last = marker;
		AbstractInsnNode i = marker.getNext();
		while (i != null) {
			if (i == blockEndLabel) {
				return last;
			}
			switch (i.getOpcode()) {
			case Opcodes.RETURN:
			case Opcodes.IRETURN:
			case Opcodes.LRETURN:
			case Opcodes.FRETURN:
			case Opcodes.DRETURN:
			case Opcodes.ARETURN:
			case Opcodes.ATHROW:
				return i;
			default:
				if (i.getOpcode() >= 0) {
					last = i;
				}
			}
			i = i.getNext();
		}
		return last;
	}

	/**
	 * Walks forward from {@code from} to find the next terminal opcode
	 * ({@code *RETURN} or {@code ATHROW}).
	 */
	private static AbstractInsnNode findTerminal(final AbstractInsnNode from) {
		AbstractInsnNode i = from.getNext();
		while (i != null) {
			switch (i.getOpcode()) {
			case Opcodes.RETURN:
			case Opcodes.IRETURN:
			case Opcodes.LRETURN:
			case Opcodes.FRETURN:
			case Opcodes.DRETURN:
			case Opcodes.ARETURN:
			case Opcodes.ATHROW:
				return i;
			default:
				break;
			}
			i = i.getNext();
		}
		return null;
	}

}
