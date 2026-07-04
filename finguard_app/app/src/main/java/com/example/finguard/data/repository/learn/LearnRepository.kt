package com.example.finguard.data.repository.learn

import kotlinx.coroutines.delay

data class Mcq(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctOptionIndex: Int
)

data class ShortVideo(
    val id: String,
    val title: String,
    val youtubeVideoId: String
)

class LearnRepository {

    // Simulating a network call
    suspend fun fetchMcqs(): List<Mcq> {
        delay(500) // Mock latency
        return listOf(
            Mcq(
                id = "mcq_1",
                question = "You receive an SMS claiming your bank account will be blocked unless you update your KYC via a provided link. What should you do?",
                options = listOf(
                    "Click the link and quickly update KYC to avoid blocking",
                    "Forward the SMS to friends to warn them",
                    "Ignore the SMS and check your account status through the official banking app",
                    "Reply to the SMS asking for more details"
                ),
                correctOptionIndex = 2
            ),
            Mcq(
                id = "mcq_2",
                question = "Which of the following is a strong indicator of a phishing email?",
                options = listOf(
                    "The email addresses you by your full name",
                    "It creates a false sense of urgency and asks for sensitive info",
                    "It comes from a well-known company like Google or Amazon",
                    "It has a professional logo and design"
                ),
                correctOptionIndex = 1
            ),
            Mcq(
                id = "mcq_3",
                question = "A caller claims to be from tech support and says your computer is infected with a virus. They ask you to download software to fix it. This is an example of:",
                options = listOf(
                    "A legitimate tech support call",
                    "Vishing (Voice Phishing)",
                    "A routine security check",
                    "Smishing (SMS Phishing)"
                ),
                correctOptionIndex = 1
            ),
            Mcq(
                id = "mcq_4",
                question = "What does the 's' in 'https' stand for in a website URL?",
                options = listOf(
                    "System",
                    "Software",
                    "Secure",
                    "Server"
                ),
                correctOptionIndex = 2
            ),
            Mcq(
                id = "mcq_5",
                question = "Someone offers you a guaranteed high-return investment with zero risk on a messaging app. You should:",
                options = listOf(
                    "Invest a small amount to test it",
                    "Share your bank details to get started",
                    "Recognize it as a likely investment scam and block the user",
                    "Ask for their identification documents"
                ),
                correctOptionIndex = 2
            )
        )
    }

    suspend fun fetchShorts(): List<ShortVideo> {
        delay(500)
        return listOf(
            ShortVideo("short_1", "How to Spot a Phishing Scam", "b_hJkC85fR0"), // Sample video ID
            ShortVideo("short_2", "Avoid KYC Fraud", "3oI03nN7K2M"),
            ShortVideo("short_3", "Protect Your Passwords", "o-b0-0Yy_vQ")
        )
    }
}
