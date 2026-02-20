package com.watchbridge.tools.impl

import java.io.File

interface AudioWorkerInterface {
    suspend fun generateVoice(text: String, outputPath: String): File?
}
