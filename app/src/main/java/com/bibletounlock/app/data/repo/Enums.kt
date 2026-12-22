package com.bibletounlock.app.data.repo

/** Stored names may come from a newer app version (restored backup), so an unknown one must not crash. */
internal inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? = enumValues<T>().find { it.name == name }
