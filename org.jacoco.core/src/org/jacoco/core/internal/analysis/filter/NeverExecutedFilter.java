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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

/**
 * Filters coverage for blocks intentionally marked as unreachable dead code.
 *
 * <p>
 * The marker is a call to a public static no-arg void method named
 * {@code jacocoNeverExecuted} (in any class), placed as the first statement of
 * a block that a correct program never runs: the body of an {@code if} or
 * {@code else}, a {@code switch} case, a loop body or a {@code catch} block.
 * This filter performs three actions:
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
 * A marker that is not the first statement of its block is ignored, with a
 * warning giving its file and line. A marker with no enclosing conditional
 * block is accepted with a warning, and the code from it to the next return
 * or throw instruction is ignored.
 *
 * <p>
 * Typical usage:
 *
 * <pre>
 * if (unexpectedCondition) {
 * 	Utils.jacocoNeverExecuted(); // the rest of this block is dead code
 * 	log.error(msg);
 * 	return;
 * }
 * </pre>
 */
final class NeverExecutedFilter implements IFilter {

	private static final Logger LOG = Logger
			.getLogger(NeverExecutedFilter.class.getName());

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

		// (2) and (3): find marker calls within other methods.
		// Switch dead-cases are accumulated across all markers so that multiple
		// dead cases in the same switch produce one combined replaceBranches
		// call (Map.put would otherwise let each marker overwrite the last).
		final Map<AbstractInsnNode, Set<LabelNode>> switchDeadCases = new LinkedHashMap<AbstractInsnNode, Set<LabelNode>>();
		for (final AbstractInsnNode i : methodNode.instructions) {
			if (isMarkerCall(i)) {
				applyFilter(i, methodNode, context, output, switchDeadCases);
			}
		}
		for (final Map.Entry<AbstractInsnNode, Set<LabelNode>> entry : switchDeadCases
				.entrySet()) {
			final Replacements r = liveSwitchBranches(entry.getKey(),
					entry.getValue());
			if (!r.isEmpty()) {
				output.replaceBranches(entry.getKey(), r);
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
			final MethodNode methodNode, final IFilterContext context,
			final IFilterOutput output,
			final Map<AbstractInsnNode, Set<LabelNode>> switchDeadCases) {
		// Phase 1: scan backward to locate block boundaries.
		// Collects all labels seen going backward (from innermost outward).
		// ASM inserts line-number labels between real bytecode instructions,
		// so multiple labels may appear before the real block-start label.
		// Stops at the first conditional branch, GOTO, switch, or terminal.
		// If any real instruction (not a label/frame/line) is found before a
		// controlling branch the marker is not first in the block; we warn and
		// suppress dead code only (no branch replacement).
		boolean misplaced = false;
		final List<LabelNode> candidateLabels = new ArrayList<LabelNode>();
		AbstractInsnNode blockEndLabel = null;
		AbstractInsnNode backwardConditional = null;
		AbstractInsnNode catchEntryInsn = null;

		AbstractInsnNode scan = marker.getPrevious();
		while (scan != null) {
			final int type = scan.getType();
			if (type == AbstractInsnNode.FRAME
					|| type == AbstractInsnNode.LINE) {
				scan = scan.getPrevious();
				continue;
			}
			if (type == AbstractInsnNode.LABEL) {
				candidateLabels.add((LabelNode) scan);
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
			// Catch-block entry: the compiler stores the exception as the first
			// real instruction in every handler. If a handler label precedes
			// this ASTORE/POP the marker is the first user statement in a
			// catch block, not a misplacement.
			if (op == Opcodes.ASTORE || op == Opcodes.POP) {
				final LabelNode handlerLabel = findHandlerLabelBefore(scan,
						methodNode);
				if (handlerLabel != null) {
					catchEntryInsn = scan;
					blockEndLabel = findCatchBlockEndLabel(handlerLabel);
					break;
				}
			}
			switch (op) {
			case Opcodes.TABLESWITCH:
			case Opcodes.LOOKUPSWITCH:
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
				// Real instruction before any controlling branch: marker is
				// not first in the dead block. Stop scanning immediately.
				misplaced = true;
				scan = null;
				break;
			}
		}

		if (misplaced) {
			LOG.warning(context.getSourceFileName() + ":" + markerLine(marker)
					+ ": " + MARKER_NAME
					+ "() is not the first instruction in its block"
					+ " and will be ignored in method " + methodNode.name);
			return;
		}

		// Phase 2: collect all branches controlling entry to the dead block.
		// Try each candidate label from innermost outward; the first one that
		// is actually targeted by a branch or switch is the real dead-block
		// start label.
		final List<BranchInfo> branchInfos = new ArrayList<BranchInfo>();

		for (final LabelNode candidateLabel : candidateLabels) {
			for (final AbstractInsnNode c : methodNode.instructions) {
				final int op = c.getOpcode();
				// Conditional jump into dead block: dead branch is 1 (jump).
				if (isConditionalBranch(op)
						&& ((JumpInsnNode) c).label == candidateLabel) {
					branchInfos.add(new BranchInfo(c, 1));
					// Switch targeting dead block: record switch + dead label.
				} else if (isSwitchTarget(c, candidateLabel)) {
					branchInfos.add(new BranchInfo(c, candidateLabel));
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

		// Phase 3: apply branch replacements.
		for (final BranchInfo info : branchInfos) {
			if (info.deadCaseLabel != null) {
				// Switch: accumulate dead case label; combined replacement is
				// emitted by filter() after all markers have been processed, so
				// multiple dead cases in the same switch don't overwrite each
				// other.
				Set<LabelNode> dead = switchDeadCases.get(info.branch);
				if (dead == null) {
					dead = new LinkedHashSet<LabelNode>();
					switchDeadCases.put(info.branch, dead);
				}
				dead.add(info.deadCaseLabel);
			} else if (blockEndLabel != null) {
				// Conditional: one replacement branch for the live exit.
				final Replacements replacements = new Replacements();
				replacements.add(blockEndLabel, info.branch,
						1 - info.deadBranchIndex);
				output.replaceBranches(info.branch, replacements);
			}
		}

		// Phase 4: ignore dead code from the start of the dead block to its
		// end. For catch blocks the dead block starts at the ASTORE (the
		// "catch" line itself); for all other dead blocks it starts at the
		// marker call.
		final AbstractInsnNode ignoreFrom = (catchEntryInsn != null)
				? catchEntryInsn
				: marker;
		final boolean hasSwitchInfo = !branchInfos.isEmpty()
				&& branchInfos.get(0).deadCaseLabel != null;
		final AbstractInsnNode blockEnd;
		if (hasSwitchInfo) {
			// Switch: stop at whichever boundary comes first —
			// blockEndLabel (the label at the switch's end, from a preceding
			// live-case GOTO), the start of the next case label (for
			// fall-through dead cases), or a GOTO/terminal (for break).
			blockEnd = findSwitchCaseEnd(marker, branchInfos.get(0).branch,
					blockEndLabel);
		} else if (blockEndLabel != null) {
			blockEnd = findBlockEnd(ignoreFrom, blockEndLabel);
		} else if (catchEntryInsn != null) {
			// Catch block where the try body itself throws or returns — no
			// GOTO precedes the handler, so walk forward to the terminal.
			blockEnd = findTerminal(catchEntryInsn);
		} else {
			LOG.warning(context.getSourceFileName() + ":" + markerLine(marker)
					+ ": " + MARKER_NAME
					+ "() has no enclosing conditional block in method "
					+ methodNode.name);
			blockEnd = findTerminal(marker);
		}
		if (blockEnd != null) {
			output.ignore(ignoreFrom, blockEnd);
		}
	}

	/**
	 * Walks backward from {@code insn} through FRAME, LINE, and LABEL nodes.
	 * Returns the first LABEL that is a {@code TryCatchBlockNode} handler, or
	 * {@code null} if a real instruction is reached first.
	 */
	private static LabelNode findHandlerLabelBefore(final AbstractInsnNode insn,
			final MethodNode methodNode) {
		AbstractInsnNode n = insn.getPrevious();
		while (n != null) {
			final int type = n.getType();
			if (type == AbstractInsnNode.LABEL) {
				final LabelNode candidate = (LabelNode) n;
				for (final TryCatchBlockNode tcb : methodNode.tryCatchBlocks) {
					if (tcb.handler == candidate) {
						return candidate;
					}
				}
			} else if (type != AbstractInsnNode.FRAME
					&& type != AbstractInsnNode.LINE) {
				break;
			}
			n = n.getPrevious();
		}
		return null;
	}

	/**
	 * Returns the GOTO target that skips over the catch block — i.e., the label
	 * that follows the entire try-catch statement. Walks backward from
	 * {@code handlerLabel} through pseudo-nodes to find the preceding GOTO; if
	 * no GOTO is found (try body throws or returns) returns {@code null}.
	 */
	private static AbstractInsnNode findCatchBlockEndLabel(
			final LabelNode handlerLabel) {
		AbstractInsnNode n = handlerLabel.getPrevious();
		while (n != null) {
			final int type = n.getType();
			if (type != AbstractInsnNode.FRAME && type != AbstractInsnNode.LINE
					&& type != AbstractInsnNode.LABEL) {
				if (n.getOpcode() == Opcodes.GOTO) {
					return ((JumpInsnNode) n).label;
				}
				return null;
			}
			n = n.getPrevious();
		}
		return null;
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

	private static int markerLine(final AbstractInsnNode marker) {
		AbstractInsnNode n = marker.getPrevious();
		while (n != null) {
			if (n.getType() == AbstractInsnNode.LINE) {
				return ((LineNumberNode) n).line;
			}
			n = n.getPrevious();
		}
		return -1;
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
			if (i.getOpcode() >= 0) {
				last = i;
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

	private static boolean isSwitchTarget(final AbstractInsnNode insn,
			final LabelNode label) {
		if (insn.getOpcode() == Opcodes.TABLESWITCH) {
			final TableSwitchInsnNode ts = (TableSwitchInsnNode) insn;
			if (ts.dflt == label) {
				return true;
			}
			for (final LabelNode l : ts.labels) {
				if (l == label) {
					return true;
				}
			}
		} else if (insn.getOpcode() == Opcodes.LOOKUPSWITCH) {
			final LookupSwitchInsnNode ls = (LookupSwitchInsnNode) insn;
			if (ls.dflt == label) {
				return true;
			}
			for (final LabelNode l : ls.labels) {
				if (l == label) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Builds replacement branches for a switch, suppressing each label in
	 * {@code deadCaseLabels} and keeping all remaining live arms.
	 */
	private static Replacements liveSwitchBranches(
			final AbstractInsnNode switchInsn,
			final Set<LabelNode> deadCaseLabels) {
		final List<LabelNode> labels;
		final LabelNode dflt;
		if (switchInsn.getOpcode() == Opcodes.TABLESWITCH) {
			final TableSwitchInsnNode ts = (TableSwitchInsnNode) switchInsn;
			labels = ts.labels;
			dflt = ts.dflt;
		} else {
			final LookupSwitchInsnNode ls = (LookupSwitchInsnNode) switchInsn;
			labels = ls.labels;
			dflt = ls.dflt;
		}
		final Replacements replacements = new Replacements();
		if (!deadCaseLabels.contains(dflt)) {
			replacements.add(dflt, switchInsn, 0);
		}
		final Set<LabelNode> seen = new HashSet<LabelNode>();
		int branchIndex = 0;
		for (final LabelNode label : labels) {
			if (label != dflt && seen.add(label)) {
				branchIndex++;
				if (!deadCaseLabels.contains(label)) {
					replacements.add(label, switchInsn, branchIndex);
				}
			}
		}
		return replacements;
	}

	/**
	 * Scans forward from {@code marker} to find the last instruction of the
	 * dead switch case. Stops at the first {@code GOTO} (break statement,
	 * inclusive), any terminal opcode (inclusive), {@code blockEndLabel}
	 * (exclusive — the end of the switch block from a preceding live-case
	 * GOTO), or the label of the next case of {@code switchInsn} (exclusive —
	 * to preserve fall-through into a live case).
	 */
	private static AbstractInsnNode findSwitchCaseEnd(
			final AbstractInsnNode marker, final AbstractInsnNode switchInsn,
			final AbstractInsnNode blockEndLabel) {
		AbstractInsnNode last = marker;
		AbstractInsnNode i = marker.getNext();
		while (i != null) {
			if (i == blockEndLabel) {
				return last;
			}
			if (i.getType() == AbstractInsnNode.LABEL
					&& isSwitchTarget(switchInsn, (LabelNode) i)) {
				return last;
			}
			if (i.getOpcode() == Opcodes.GOTO) {
				return i;
			}
			if (i.getOpcode() >= 0) {
				last = i;
			}
			i = i.getNext();
		}
		return last;
	}

	private static final class BranchInfo {
		final AbstractInsnNode branch;
		/** 0 = fall-through into dead block; 1 = jump; -1 for switch. */
		final int deadBranchIndex;
		/** null for conditional branches; dead arm label for switch. */
		final LabelNode deadCaseLabel;

		BranchInfo(final AbstractInsnNode branch, final int deadBranchIndex) {
			this.branch = branch;
			this.deadBranchIndex = deadBranchIndex;
			this.deadCaseLabel = null;
		}

		BranchInfo(final AbstractInsnNode branch,
				final LabelNode deadCaseLabel) {
			this.branch = branch;
			this.deadBranchIndex = -1;
			this.deadCaseLabel = deadCaseLabel;
		}
	}

}
