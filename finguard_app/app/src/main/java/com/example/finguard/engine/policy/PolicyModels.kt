package com.example.finguard.engine.policy

data class PolicyEngineInput(
    val text: String,
    val type: String,
    val platform: String?,
    val sender: SenderInfo,
    val url: UrlInfo
)

data class SenderInfo(
    val number: String,
    val name: String?,
    val isContact: Boolean,
    val isKnownFraud: Boolean
)

data class UrlInfo(
    val exists: Boolean,
    val trusted: Boolean,
    val scanResult: String
)

enum class PolicyEngineResult {
    HIGH_CONFIDENCE_FRAUD,
    UNKNOWN
}

