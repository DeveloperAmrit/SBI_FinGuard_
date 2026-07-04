package com.example.finguard.ui.learn

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.repository.learn.LearnRepository
import com.example.finguard.data.repository.learn.Mcq
import com.example.finguard.ui.BaseActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LearnActivity : BaseActivity() {

    private val repository = LearnRepository()
    private lateinit var prefs: SharedPreferences

    // Views
    private lateinit var tvScore: TextView
    private lateinit var tabLayout: TabLayout
    private lateinit var quizContainer: View
    private lateinit var recyclerShorts: RecyclerView

    // Quiz Views
    private lateinit var tvQuestionProgress: TextView
    private lateinit var tvQuestion: TextView
    private lateinit var optionsContainer: LinearLayout
    private lateinit var btnNextQuestion: MaterialButton
    private lateinit var tvQuizComplete: TextView

    // State
    private var score = 0
    private var answeredMcqIds = mutableSetOf<String>()
    
    private var allMcqs = listOf<Mcq>()
    private var currentMcqIndex = 0
    private var currentMcq: Mcq? = null
    
    private val shortsAdapter = ShortsAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_learn)

        setupCommonNavigation()
        // Assuming navLearn ID is R.id.navLearn - handled in BaseActivity setActiveNavTab?
        // Since we didn't add navLearn to setActiveNavTab in BaseActivity, let's just highlight it manually if needed, or rely on BaseActivity if updated.

        prefs = getSharedPreferences("finguard_learn_prefs", Context.MODE_PRIVATE)
        score = prefs.getInt("score", 0)
        answeredMcqIds = prefs.getStringSet("answered_mcqs", emptySet())?.toMutableSet() ?: mutableSetOf()

        tvScore = findViewById(R.id.tvScore)
        tabLayout = findViewById(R.id.tabLayout)
        quizContainer = findViewById(R.id.quizContainer)
        recyclerShorts = findViewById(R.id.recyclerShorts)

        tvQuestionProgress = findViewById(R.id.tvQuestionProgress)
        tvQuestion = findViewById(R.id.tvQuestion)
        optionsContainer = findViewById(R.id.optionsContainer)
        btnNextQuestion = findViewById(R.id.btnNextQuestion)
        tvQuizComplete = findViewById(R.id.tvQuizComplete)

        tvScore.text = score.toString()

        // Setup Shorts RecyclerView
        recyclerShorts.layoutManager = LinearLayoutManager(this)
        recyclerShorts.adapter = shortsAdapter

        // Setup Tabs
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                when (tab?.position) {
                    0 -> { // Quiz
                        quizContainer.visibility = View.VISIBLE
                        recyclerShorts.visibility = View.GONE
                    }
                    1 -> { // Shorts
                        quizContainer.visibility = View.GONE
                        recyclerShorts.visibility = View.VISIBLE
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        btnNextQuestion.setOnClickListener {
            loadNextQuestion()
        }

        loadData()
    }

    private fun loadData() {
        lifecycleScope.launch {
            // Fetch Shorts
            val shorts = withContext(Dispatchers.IO) { repository.fetchShorts() }
            shortsAdapter.submitList(shorts)

            // Fetch MCQs
            val mcqs = withContext(Dispatchers.IO) { repository.fetchMcqs() }
            allMcqs = mcqs
            
            // Find the first unanswered question
            currentMcqIndex = allMcqs.indexOfFirst { !answeredMcqIds.contains(it.id) }
            
            if (currentMcqIndex == -1) {
                showQuizComplete()
            } else {
                displayQuestion(allMcqs[currentMcqIndex])
            }
        }
    }

    private fun loadNextQuestion() {
        currentMcqIndex++
        
        // Find next unanswered
        while (currentMcqIndex < allMcqs.size && answeredMcqIds.contains(allMcqs[currentMcqIndex].id)) {
            currentMcqIndex++
        }

        if (currentMcqIndex >= allMcqs.size) {
            showQuizComplete()
        } else {
            displayQuestion(allMcqs[currentMcqIndex])
        }
    }

    private fun displayQuestion(mcq: Mcq) {
        currentMcq = mcq
        tvQuestionProgress.text = "Question ${currentMcqIndex + 1}/${allMcqs.size}"
        tvQuestion.text = mcq.question
        
        btnNextQuestion.visibility = View.GONE
        optionsContainer.removeAllViews()

        mcq.options.forEachIndexed { index, optionText ->
            val btnOption = MaterialButton(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 16)
                }
                text = optionText
                isAllCaps = false
                setTextColor(ContextCompat.getColor(context, R.color.home_text_white))
                setBackgroundColor(Color.parseColor("#333333"))
                cornerRadius = 12
                
                setOnClickListener {
                    onOptionSelected(this, index, mcq)
                }
            }
            optionsContainer.addView(btnOption)
        }
    }

    private fun onOptionSelected(selectedButton: MaterialButton, selectedIndex: Int, mcq: Mcq) {
        // Disable all buttons
        for (i in 0 until optionsContainer.childCount) {
            optionsContainer.getChildAt(i).isClickable = false
        }

        val isCorrect = (selectedIndex == mcq.correctOptionIndex)

        if (isCorrect) {
            selectedButton.setBackgroundColor(Color.parseColor("#4CAF50")) // Green
            score += 4
        } else {
            selectedButton.setBackgroundColor(Color.parseColor("#F44336")) // Red
            score -= 1
            
            // Highlight correct answer
            val correctButton = optionsContainer.getChildAt(mcq.correctOptionIndex) as MaterialButton
            correctButton.setBackgroundColor(Color.parseColor("#4CAF50"))
        }

        // Save progress
        answeredMcqIds.add(mcq.id)
        prefs.edit()
            .putInt("score", score)
            .putStringSet("answered_mcqs", answeredMcqIds)
            .apply()

        tvScore.text = score.toString()
        btnNextQuestion.visibility = View.VISIBLE
    }

    private fun showQuizComplete() {
        tvQuestionProgress.visibility = View.GONE
        tvQuestion.visibility = View.GONE
        optionsContainer.visibility = View.GONE
        btnNextQuestion.visibility = View.GONE
        
        tvQuizComplete.visibility = View.VISIBLE
    }
}
