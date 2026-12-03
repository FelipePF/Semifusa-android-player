package io.github.felipepf.semifusa.data

import kotlin.time.Duration

interface BaseSong {
    val length: Duration
    val date: PartialDate?
    val disk: Int?
    val track: Int?
}