package com.pulse.engine.eventbus

import io.micronaut.runtime.Micronaut

fun main(args: Array<String>) {
    Micronaut.build()
        .args(*args)
        .packages("com.pulse.engine")
        .start()
}
