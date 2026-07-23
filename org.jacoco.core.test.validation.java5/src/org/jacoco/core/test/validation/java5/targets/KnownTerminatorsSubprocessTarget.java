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

/**
 * Subprocess target for {@code KnownTerminatorsSubprocessTest}. Calls
 * {@code System.exit(0)} so the subprocess test can verify that the pre-call
 * probe fires and the call is reported as {@code FULLY_COVERED}.
 */
public class KnownTerminatorsSubprocessTarget {

	public static void main(final String[] args) {
		System.exit(0);
	}

}
