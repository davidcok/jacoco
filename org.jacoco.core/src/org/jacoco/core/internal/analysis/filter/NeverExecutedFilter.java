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

import java.util.ArrayList;
import java.util.List;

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
 * <li><b>Branch suppression:</b> finds all conditional branches whose jump or
 * fall-through path leads into the dead block and replaces each with a single
 * replacement branch tracking the live exit path. This handles simple
 * fall-through ({@code if (bad) { dead; }}), else patterns ({@code if (ok) {
 * live; } else { dead; }}), and compound conditions with {@code &&} or
 * {@code ||} in either position.</li>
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
				applyFilter(i, methodNode, output);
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
			final MethodNode methodNode, final IFilterOutput output) {
		// Phase 1: scan backward to locate block boundaries.
		// Collects all labels seen going backward (from innermost outward).
		// ASM inserts line-number labels between real bytecode instructions,
		// so multiple labels may appear before the real block-start label.
		// Stops at the first conditional branch, GOTO, or terminal.
		final List<AbstractInsnNode> candidateLabels = new ArrayList<AbstractInsnNode>();
		AbstractInsnNode blockEndLabel = null;
		AbstractInsnNode backwardConditional = null;

		AbstractInsnNode scan = marker.getPrevious();
		while (scan != null) {
			final int type = scan.getType();
			if (type == AbstractInsnNode.FRAME
					|| type == AbstractInsnNode.LINE) {
				scan = scan.getPrevious();
				continue;
			}
			if (type == AbstractInsnNode.LABEL) {
				candidateLabels.add(scan);
				scan = scan.getPrevious();
				continue;
			}
			final int op = scan.getOpcode();
			if (isConditionalBranch(op)) {
				backwardConditional = scan;
				blockEndLabel = ((JumpInsnNode) scan).label;
				break;
			}
			if (op == Opcodes.GOTO) {
				blockEndLabel = ((JumpInsnNode) scan).label;
				break;
			}
			switch (op) {
			case Opcodes.RETURN:
			case Opcodes.IRETURN:
			case Opcodes.LRETURN:
			case Opcodes.FRETURN:
			case Opcodes.DRETURN:
			case Opcodes.ARETURN:
			case Opcodes.ATHROW:
				scan = null;
				break;
			default:
				scan = scan.getPrevious();
				break;
			}
		}

		// Phase 2: collect all conditional branches controlling entry to the
		// dead block. Try each candidate label from innermost outward; the
		// first one that is actually targeted by a branch (or whose predecessor
		// is a conditional) is the real dead-block-start label.
		final List<BranchInfo> branchInfos = new ArrayList<BranchInfo>();

		for (final AbstractInsnNode candidateLabel : candidateLabels) {
			// Label scan: branches that JUMP into the dead block have
			// .label == candidateLabel; their dead branch is branch 1 (jump).
			for (final AbstractInsnNode c : methodNode.instructions) {
				if (isConditionalBranch(c.getOpcode())
						&& ((JumpInsnNode) c).label == candidateLabel) {
					branchInfos.add(new BranchInfo(c, 1));
				}
			}
			// Predecessor scan: the branch whose FALL-THROUGH reaches
			// candidateLabel has its dead branch as branch 0 (fall-through).
			final AbstractInsnNode pred = realPredecessor(candidateLabel);
			if (pred != null && isConditionalBranch(pred.getOpcode())
					&& !containsBranch(branchInfos, pred)) {
				branchInfos.add(new BranchInfo(pred, 0));
			}
			if (!branchInfos.isEmpty()) {
				break;
			}
		}
		// Fallback: if no label led to real branches (all were spurious
		// line-number labels with no branches), and we found a backward
		// conditional, treat it as a simple fall-through into the dead block.
		if (branchInfos.isEmpty() && backwardConditional != null) {
			branchInfos.add(new BranchInfo(backwardConditional, 0));
		}

		// Phase 3: apply branch replacements. Each dead branch is replaced by
		// a single replacement branch tracking the live exit path.
		if (blockEndLabel != null) {
			for (final BranchInfo info : branchInfos) {
				final Replacements replacements = new Replacements();
				replacements.add(blockEndLabel, info.branch,
						1 - info.deadBranchIndex);
				output.replaceBranches(info.branch, replacements);
			}
		}

		// Phase 4: ignore dead code from the marker to the end of the block.
		final AbstractInsnNode blockEnd = (blockEndLabel != null)
				? findBlockEnd(marker, blockEndLabel)
				: findTerminal(marker);
		if (blockEnd != null) {
			output.ignore(marker, blockEnd);
		}
	}

	private static boolean isConditionalBranch(final int opcode) {
		switch (opcode) {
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
			return true;
		default:
			return false;
		}
	}

	/**
	 * Returns the first non-pseudo instruction strictly before {@code node},
	 * skipping FRAME, LABEL, and LINE nodes.
	 */
	private static AbstractInsnNode realPredecessor(
			final AbstractInsnNode node) {
		AbstractInsnNode i = node.getPrevious();
		while (i != null) {
			final int type = i.getType();
			if (type != AbstractInsnNode.FRAME && type != AbstractInsnNode.LABEL
					&& type != AbstractInsnNode.LINE) {
				return i;
			}
			i = i.getPrevious();
		}
		return null;
	}

	private static boolean containsBranch(final List<BranchInfo> infos,
			final AbstractInsnNode branch) {
		for (final BranchInfo info : infos) {
			if (info.branch == branch) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Walks forward from {@code marker} to find the last instruction of the
	 * dead block. Stops just before {@code blockEndLabel} or at a terminal
	 * opcode, whichever comes first.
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

	private static final class BranchInfo {
		final AbstractInsnNode branch;
		/** 0 = fall-through into dead block; 1 = jump into dead block. */
		final int deadBranchIndex;

		BranchInfo(final AbstractInsnNode branch, final int deadBranchIndex) {
			this.branch = branch;
			this.deadBranchIndex = deadBranchIndex;
		}
	}

}
