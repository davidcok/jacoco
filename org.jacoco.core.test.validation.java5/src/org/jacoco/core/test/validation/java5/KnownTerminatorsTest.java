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
package org.jacoco.core.test.validation.java5;

import org.jacoco.core.test.validation.ValidationTestBase;
import org.jacoco.core.test.validation.java5.targets.KnownTerminatorsTarget;

/**
 * Validates that calls to JVM-terminating methods ({@code System.exit} and
 * {@code Runtime.halt}) are suppressed to {@code EMPTY} by
 * {@code KnownTerminatorsFilter}.
 */
public class KnownTerminatorsTest extends ValidationTestBase {

	public KnownTerminatorsTest() {
		super(KnownTerminatorsTarget.class);
	}

}
