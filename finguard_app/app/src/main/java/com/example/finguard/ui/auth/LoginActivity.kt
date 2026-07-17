package com.example.finguard.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.finguard.BuildConfig
import com.example.finguard.MainActivity
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityPrefs
import com.example.finguard.accessibility.AppTheme
import com.example.finguard.accessibility.ColorBlindMode
import com.example.finguard.accessibility.Languages
import com.example.finguard.accessibility.LocaleManager
import com.google.android.material.switchmaterial.SwitchMaterial
import com.example.finguard.data.auth.AuthManager
import com.example.finguard.data.remote.BankApiClient
import com.example.finguard.data.remote.RequestOtpRequest
import com.example.finguard.data.remote.VerifyOtpRequest
import com.example.finguard.engine.dal.DalConfig
import com.example.finguard.util.PipelineLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App login: a registered bank user signs in with their **account number** and an
 * **OTP** sent to their registered mobile. On success we persist the session
 * ([AuthManager]) and hand the account to the DAL, then enter the app.
 *
 * This is the launcher activity; if a session already exists it forwards straight
 * to [MainActivity].
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var etAccount: EditText
    private lateinit var etOtp: EditText
    private lateinit var btnPrimary: Button
    private lateinit var btnResend: Button
    private lateinit var tvStatus: TextView
    private lateinit var otpGroup: View

    private var otpSent = false
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.applyColorBlind(this)

        // Already signed in → straight into the app.
        if (AuthManager.isLoggedIn(this)) {
            goToMain()
            return
        }

        setContentView(R.layout.activity_login)

        etAccount = findViewById(R.id.etLoginAccount)
        etOtp = findViewById(R.id.etLoginOtp)
        btnPrimary = findViewById(R.id.btnLoginPrimary)
        btnResend = findViewById(R.id.btnLoginResend)
        tvStatus = findViewById(R.id.tvLoginStatus)
        otpGroup = findViewById(R.id.otpGroup)

        btnPrimary.setOnClickListener { if (!otpSent) requestOtp() else verifyOtp() }
        btnResend.setOnClickListener { requestOtp() }

        setupPersonalization()
    }

    /**
     * Language, spoken language, colour-vision and voice options live inline on the
     * login screen (not a popup), so they're always available — including after a
     * sign-out, which returns here. Changes persist immediately; the same controls
     * are also in Settings once signed in.
     */
    private fun setupPersonalization() {
        // App language
        val appLangs = Languages.appLanguages
        val spApp = findViewById<Spinner>(R.id.spLoginAppLang)
        spApp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, appLangs.map { it.nativeName }
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spApp.setSelection(
            appLangs.indexOfFirst { it.tag == AccessibilityPrefs.appLanguage(this) }.coerceAtLeast(0)
        )
        spApp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val tag = appLangs[pos].tag
                if (tag != AccessibilityPrefs.appLanguage(this@LoginActivity)) {
                    AccessibilityPrefs.setAppLanguage(applicationContext, tag)
                    LocaleManager.apply(tag) // recreates in the new language
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        // Spoken language (chatbot + voice)
        val spoken = Languages.spokenLanguages
        val spSpoken = findViewById<Spinner>(R.id.spLoginSpokenLang)
        spSpoken.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, spoken.map { Languages.label(it.tag) }
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spSpoken.setSelection(
            spoken.indexOfFirst { it.tag == AccessibilityPrefs.spokenLanguage(this) }.coerceAtLeast(0)
        )
        spSpoken.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                AccessibilityPrefs.setSpokenLanguage(applicationContext, spoken[pos].tag)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        // Colour vision (recolours the whole app)
        val modes = listOf(
            ColorBlindMode.NONE, ColorBlindMode.DEUTERANOPIA,
            ColorBlindMode.PROTANOPIA, ColorBlindMode.TRITANOPIA
        )
        val spColor = findViewById<Spinner>(R.id.spLoginColorVision)
        spColor.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, modes.map { it.label }
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spColor.setSelection(modes.indexOf(AccessibilityPrefs.colorBlindMode(this)).coerceAtLeast(0))
        spColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val mode = modes[pos]
                if (mode != AccessibilityPrefs.colorBlindMode(this@LoginActivity)) {
                    AccessibilityPrefs.setColorBlindMode(applicationContext, mode)
                    recreate() // re-apply the colour-blind overlay to this screen
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        // Voice notifications
        val swVoice = findViewById<SwitchMaterial>(R.id.switchLoginVoice)
        swVoice.isChecked = AccessibilityPrefs.audioWarnings(this)
        swVoice.setOnCheckedChangeListener { _, checked ->
            AccessibilityPrefs.setAudioWarnings(applicationContext, checked)
        }
    }

    private fun requestOtp() {
        val account = etAccount.text.toString().trim()
        if (account.length < 4) {
            setStatus("Enter your account number.")
            return
        }
        setBusy(true, "Sending OTP…")
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    BankApiClient.bankApi.requestOtp(RequestOtpRequest(account))
                }
            }
            setBusy(false)
            result.onSuccess { resp ->
                val data = resp.body()?.data
                if (resp.isSuccessful && resp.body()?.ok == true) {
                    otpSent = true
                    otpGroup.visibility = View.VISIBLE
                    btnResend.visibility = View.VISIBLE
                    btnPrimary.text = "Verify & sign in"
                    val masked = data?.maskedMobile?.let { " to $it" } ?: ""
                    val dev = if (BuildConfig.DEBUG && !data?.devCode.isNullOrBlank())
                        "  (dev OTP: ${data?.devCode})" else ""
                    setStatus("OTP sent$masked.$dev")
                } else {
                    setStatus(resp.body()?.error?.message ?: "Couldn't send OTP. Check the account number.")
                }
            }.onFailure {
                setStatus("Can't reach the bank. Check your connection and try again.")
            }
        }
    }

    private fun verifyOtp() {
        val account = etAccount.text.toString().trim()
        val otp = etOtp.text.toString().trim()
        if (otp.isBlank()) {
            setStatus("Enter the OTP.")
            return
        }
        setBusy(true, "Verifying…")
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    BankApiClient.bankApi.verifyOtp(VerifyOtpRequest(account, otp))
                }
            }
            setBusy(false)
            result.onSuccess { resp ->
                val data = resp.body()?.data
                val token = data?.token
                if (resp.isSuccessful && resp.body()?.ok == true && !token.isNullOrBlank()) {
                    val session = AuthManager.Session(
                        token = token,
                        accountNumber = data?.account?.accountNumber ?: account,
                        userId = data?.user?.id ?: account,
                        fullName = data?.user?.fullName,
                        mobileNumber = data?.user?.mobileNumber
                    )
                    AuthManager.save(this@LoginActivity, session)
                    // Hand the account to the DAL so a lock freezes THIS user's bank.
                    DalConfig.setAccountNumber(this@LoginActivity, session.accountNumber)
                    PipelineLogger.info(applicationContext, "AUTH",
                        "🔑 Signed in", "account=****${session.accountNumber.takeLast(4)}")
                    goToMain()
                } else {
                    setStatus(resp.body()?.error?.message ?: "Incorrect or expired OTP.")
                }
            }.onFailure {
                setStatus("Can't reach the bank. Check your connection and try again.")
            }
        }
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun setBusy(b: Boolean, status: String? = null) {
        busy = b
        btnPrimary.isEnabled = !b
        btnResend.isEnabled = !b
        if (status != null) setStatus(status)
    }

    private fun setStatus(text: String) {
        tvStatus.text = text
        tvStatus.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }
}
