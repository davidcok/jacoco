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
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Filters the {@code return} that immediately follows a call to a known JVM
 * terminator ({@code System.exit} or {@code Runtime.halt}). Because those calls
 * never return, the subsequent {@code return} is unreachable dead code that the
 * compiler emits for the closing brace of the method. This filter suppresses it
 * so that the closing brace is reported as {@code EMPTY} rather than
 * {@code NOT_COVERED}.
 *
 * <p>
 * Only the {@code return} that is the very next executable instruction after
 * the terminator call is suppressed. Any other instructions between the
 * terminator and the {@code return} are left as {@code NOT_COVERED}, since they
 * represent code that can never execute and should be visible to the user.
 */
class KnownTerminatorReturnFilter implements IFilter {

	public void filter(final MethodNode methodNode,
			final IFilterContext context, final IFilterOutput output) {
		for (AbstractInsnNode insn = methodNode.instructions
				.getFirst(); insn != null; insn = insn.getNext()) {
			if (isKnownTerminator(insn)) {
				final AbstractInsnNode next = nextExecutable(insn);
				if (next != null && isReturn(next.getOpcode())) {
					output.ignore(next, next);
				}
			}
		}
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

	private static AbstractInsnNode nextExecutable(AbstractInsnNode insn) {
		insn = insn.getNext();
		while (insn != null && !isExecutable(insn)) {
			insn = insn.getNext();
		}
		return insn;
	}

	private static boolean isExecutable(final AbstractInsnNode insn) {
		return insn.getType() != AbstractInsnNode.LABEL
				&& insn.getType() != AbstractInsnNode.LINE
				&& insn.getType() != AbstractInsnNode.FRAME;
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
