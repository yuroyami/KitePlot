/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

/**
 * Asks for an opt-in where code extends a type of KitePlot, such as a scale transform or a coordinate system of your own. A later
 * version can add a member to such a type, and then every class that extends it must follow. Code that only uses the type needs no
 * opt-in.
 */
@RequiresOptIn(message = "A later version of KitePlot can add members to this type. A class that extends it must then follow.")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS)
@MustBeDocumented
public annotation class KitePlotExtensionApi
