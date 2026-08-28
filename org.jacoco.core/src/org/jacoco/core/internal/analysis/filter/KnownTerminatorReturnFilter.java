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
 * Filters unreachable dead code that follows a call to a known JVM terminator
 * ({@code System.exit} or {@code Runtime.halt}). Because those calls never
 * return, whatever the compiler placed right after one is unreachable. Two
 * shapes of dead code are recognized:
 * <ol>
 * <li>The implicit {@code return} (closing brace) at the end of a method whose
 * last statement is a terminator call -- reported as {@code EMPTY} rather than
 * {@code NOT_COVERED}.</li>
 * <li>A straight-line "construct an exception and throw it" tail with nothing
 * reachable afterward -- the idiom used by e.g. Kotlin's
 * {@code kotlin.system.exitProcess}, an {@code inline} function declared to
 * return {@code Nothing} whose body is exactly {@code System.exit(status);
 * throw RuntimeException(...)}; being {@code inline}, that whole body is
 * spliced directly into the caller at the call site, so it appears here as
 * ordinary (if unreachable) bytecode, not a separate method call. The entire
 * dead run, from the first instruction after the terminator through the
 * {@code athrow}, is suppressed the same way -- including the {@code athrow}'s
 * own inherent branch (exit-via-exception), which {@link IFilterOutput#ignore}
 * alone doesn't touch: it's redefined ({@link IFilterOutput#replaceBranches})
 * to mirror the terminator call's own always-covered-when-reached branch,
 * rather than being left as a branch that can never be observed covered.</li>
 * </ol>
 * Two conditions must hold for either suppression to apply:
 * <ol>
 * <li>The dead code is the very next executable instruction after the
 * terminator, with no jump-target label between them (which would indicate it
 * is reachable from a non-terminator path), and, for the throw case, no
 * jump-target label anywhere within the straight-line run either.</li>
 * <li>Nothing follows the dead code's own last instruction. This distinguishes
 * unreachable compiler-generated (or, for the throw case, merely
 * unreachable-in-practice) code from code the user wrote that is genuinely
 * reachable from elsewhere -- e.g. an explicit {@code return;} inside a branch,
 * which is followed by the remainder of the method.</li>
 * </ol>
 * Anything that does not satisfy both conditions is left as
 * {@code NOT_COVERED}, since it represents code that can never execute but that
 * this filter cannot prove unreachable.
 */
class KnownTerminatorReturnFilter implements IFilter {

	public void filter(final MethodNode methodNode,
			final IFilterContext context, final IFilterOutput output) {
		final Set<AbstractInsnNode> barriers = collectBarriers(methodNode);
		for (AbstractInsnNode insn = methodNode.instructions
				.getFirst(); insn != null; insn = insn.getNext()) {
			if (isKnownTerminator(insn)) {
				final AbstractInsnNode next = nextExecutable(insn, barriers);
				if (next == null) {
					continue;
				}
				if (isReturn(next.getOpcode())
						&& nextExecutable(next, barriers) == null) {
					output.ignore(next, next);
					continue;
				}
				final AbstractInsnNode throwEnd = findUnreachableThrowEnd(next,
						barriers);
				if (throwEnd != null) {
					output.ignore(next, throwEnd);
					// ignore() only removes the dead instructions themselves
					// from counting -- it doesn't touch a separate, spurious
					// branch that lands on the TERMINATOR CALL itself: the
					// known-terminator pre-call probe (elsewhere in this
					// fork) gives it one real branch (was the probe hit --
					// always yes, once reached), but visiting that call
					// doesn't suppress the normal "wire to next instruction"
					// bookkeeping, so building the following (now-dead)
					// instruction adds a SECOND branch to the SAME call,
					// whose target can never be marked executed (the JVM is
					// already gone by then) -- an always-missed branch no
					// matter what. Collapse the terminator call's branch set
					// down to just its own original branch 0 (the pre-call
					// probe, which does reflect real reachability), dropping
					// the spurious second one entirely.
					final Replacements replacements = new Replacements();
					replacements.add(insn, insn, 0);
					output.replaceBranches(insn, replacements);
				}
			}
		}
	}

	/**
	 * If the straight-line run of instructions starting at {@code start} (no
	 * jump/switch/exception-handler targets anywhere in the run -- see
	 * {@code barriers}) ends in an {@code athrow} with nothing reachable after
	 * it, returns that {@code athrow} instruction. Otherwise returns
	 * {@code null}. Deliberately doesn't require any particular shape between
	 * {@code start} and the {@code athrow} (a {@code new}/{@code dup}/argument-
	 * loading/{@code invokespecial <init>} sequence is the common case, but
	 * nothing here depends on that specifically) -- once the run is confirmed
	 * unreachable from anywhere else and terminates in a throw with nothing
	 * following, its own internal shape can't matter to whether it's dead.
	 */
	private static AbstractInsnNode findUnreachableThrowEnd(
			final AbstractInsnNode start,
			final Set<AbstractInsnNode> barriers) {
		AbstractInsnNode insn = start;
		while (insn != null && insn.getType() != AbstractInsnNode.LABEL) {
			if (insn.getOpcode() == Opcodes.ATHROW) {
				return nextExecutable(insn, barriers) == null ? insn : null;
			}
			insn = nextExecutable(insn, barriers);
		}
		return null;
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
