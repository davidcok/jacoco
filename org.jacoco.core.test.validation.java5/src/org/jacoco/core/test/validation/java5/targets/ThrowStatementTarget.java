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

import org.jacoco.core.test.validation.targets.Stubs.StubException;

/**
 * Baseline validation: does JaCoCo report an executed {@code throw} statement
 * as covered, even though it does not return?
 */
public class ThrowStatementTarget {

	public static void main(String[] args) {
		try {
			executedThrow();
		} catch (StubException e) {
		}
	}

	/** throw IS reached at runtime: must be reported as fully covered. */
	private static void executedThrow() {
		throw new StubException(); // assertFullyCovered()
	}

	/** throw is NEVER reached at runtime: must be reported as not covered. */
	private static void notExecutedThrow() {
		throw new StubException(); // assertNotCovered()
	}

}
