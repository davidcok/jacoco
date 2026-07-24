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

import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

/**
 * Filters the implicit {@code return} (closing brace) that follows a call to a
 * known JVM terminator ({@code System.exit} or {@code Runtime.halt}). Because
 * those calls never return, the compiler-generated {@code return} at the end of
 * such a method is unreachable dead code. This filter suppresses it so the
 * closing brace is reported as {@code EMPTY} rather than {@code NOT_COVERED}.
 *
 * <p>
 * Two conditions must hold for the suppression to apply:
 * <ol>
 * <li>The {@code return} is the very next executable instruction after the
 * terminator, with no jump-target label between them (which would indicate the
 * {@code return} is reachable from a non-terminator path).</li>
 * <li>The {@code return} is the last instruction in the method — nothing
 * follows it. This distinguishes the implicit closing-brace {@code return} from
 * an explicit {@code return;} statement inside a branch, which is followed by
 * the remainder of the method.</li>
 * </ol>
 * Any instructions that do not satisfy both conditions are left as
 * {@code NOT_COVERED}, since they represent code the user wrote that can never
 * execute.
 */
class KnownTerminatorReturnFilter implements IFilter {

	public void filter(final MethodNode methodNode,
			final IFilterContext context, final IFilterOutput output) {
		final Set<AbstractInsnNode> barriers = collectBarriers(methodNode);
		for (AbstractInsnNode insn = methodNode.instructions
				.getFirst(); insn != null; insn = insn.getNext()) {
			if (isKnownTerminator(insn)) {
				final AbstractInsnNode next = nextExecutable(insn, barriers);
				if (next != null && isReturn(next.getOpcode())
						&& nextExecutable(next, barriers) == null) {
					output.ignore(next, next);
				}
			}
		}
	}

	private static Set<AbstractInsnNode> collectBarriers(
			final MethodNode methodNode) {
		final Set<AbstractInsnNode> barriers = new HashSet<AbstractInsnNode>();
		for (AbstractInsnNode insn = methodNode.instructions
				.getFirst(); insn != null; insn = insn.getNext()) {
			if (insn instanceof JumpInsnNode) {
				barriers.add(((JumpInsnNode) insn).label);
			} else if (insn instanceof TableSwitchInsnNode) {
				final TableSwitchInsnNode sw = (TableSwitchInsnNode) insn;
				barriers.add(sw.dflt);
				barriers.addAll(sw.labels);
			} else if (insn instanceof LookupSwitchInsnNode) {
				final LookupSwitchInsnNode sw = (LookupSwitchInsnNode) insn;
				barriers.add(sw.dflt);
				barriers.addAll(sw.labels);
			}
		}
		for (final TryCatchBlockNode tcb : methodNode.tryCatchBlocks) {
			barriers.add(tcb.start);
			barriers.add(tcb.handler);
		}
		return barriers;
	}

	/**
	 * Returns the next node that is either a real instruction or a jump-target
	 * label (a barrier). Returns {@code null} if the end of the instruction
	 * list is reached with no such node.
	 */
	private static AbstractInsnNode nextExecutable(AbstractInsnNode insn,
			final Set<AbstractInsnNode> barriers) {
		for (insn = insn.getNext(); insn != null; insn = insn.getNext()) {
			final int type = insn.getType();
			if (type != AbstractInsnNode.LABEL && type != AbstractInsnNode.LINE
					&& type != AbstractInsnNode.FRAME) {
				return insn;
			}
			if (type == AbstractInsnNode.LABEL && barriers.contains(insn)) {
				return insn;
			}
		}
		return null;
	}

	private static boolean isKnownTerminator(final AbstractInsnNode insn) {
		if (insn.getType() != AbstractInsnNode.METHOD_INSN) {
			return false;
		}
		final MethodInsnNode m = (MethodInsnNode) insn;
		if (m.getOpcode() == Opcodes.INVOKESTATIC
				&& "java/lang/System".equals(m.owner) && "exit".equals(m.name)
				&& "(I)V".equals(m.desc)) {
			return true;
		}
		if (m.getOpcode() == Opcodes.INVOKEVIRTUAL
				&& "java/lang/Runtime".equals(m.owner) && "halt".equals(m.name)
				&& "(I)V".equals(m.desc)) {
			return true;
		}
		return false;
	}

	private static boolean isReturn(final int opcode) {
		switch (opcode) {
		case Opcodes.RETURN:
		case Opcodes.IRETURN:
		case Opcodes.LRETURN:
		case Opcodes.FRETURN:
		case Opcodes.DRETURN:
		case Opcodes.ARETURN:
			return true;
		default:
			return false;
		}
	}

}
