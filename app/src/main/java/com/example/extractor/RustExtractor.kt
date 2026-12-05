package com.example.extractor

object RustExtractor {
  init {
    try {
      System.loadLibrary("nexodl_rust_core")
    } catch (e: Throwable) {
      // Fallback if native library is not yet packaged or loaded
    }
  }

  private external fun nativeParseAndClean(input: String): String

  fun parseAndClean(input: String): String {
    return try {
      nativeParseAndClean(input)
    } catch (e: Throwable) {
      input.trim()
    }
  }
}
