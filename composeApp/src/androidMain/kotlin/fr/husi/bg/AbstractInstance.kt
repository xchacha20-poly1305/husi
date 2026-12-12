package fr.husi.bg

import java.io.Closeable

interface AbstractInstance : Closeable {

    suspend fun launch()

}