package com.example.finguard.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.PatternEntity
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PoePatternListActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var tvEmptyState: TextView
    private lateinit var tabLayout: TabLayout
    private lateinit var adapter: PatternAdapter

    private var allPatterns: List<PatternEntity> = emptyList()
    private var currentFilter: String = "ACTIVE"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_poe_pattern_list)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        recyclerView = findViewById(R.id.recyclerView)
        tvEmptyState = findViewById(R.id.tvEmptyState)
        tabLayout = findViewById(R.id.tabLayout)

        adapter = PatternAdapter { pattern ->
            val intent = Intent(this, PoePatternDetailActivity::class.java).apply {
                putExtra(PoePatternDetailActivity.EXTRA_PATTERN_ID, pattern.id)
            }
            startActivity(intent)
        }
        
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                currentFilter = tab?.text?.toString() ?: "ACTIVE"
                applyFilter()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        loadData()
    }

    private fun loadData() {
        val patternDao = AppDatabase.getDatabase(this).patternDao()
        lifecycleScope.launch {
            patternDao.observeAllPatterns().collectLatest { patterns ->
                allPatterns = patterns
                applyFilter()
            }
        }
    }

    private fun applyFilter() {
        val filteredList = allPatterns.filter { it.status == currentFilter }
        adapter.submitList(filteredList)
        if (filteredList.isEmpty()) {
            tvEmptyState.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            tvEmptyState.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
        }
    }
}
