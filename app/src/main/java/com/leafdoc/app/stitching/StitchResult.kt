package com.leafdoc.app.stitching

import android.graphics.Bitmap

sealed class StitchResult {
    data class Success(val bitmap: Bitmap) : StitchResult()
    data class Error(val message: String) : StitchResult()
}
