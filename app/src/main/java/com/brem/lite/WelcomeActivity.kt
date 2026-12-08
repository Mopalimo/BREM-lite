package com.brem.lite

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

class WelcomeActivity : AppCompatActivity() {
    private var selectedLanguage: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val preferences = getSharedPreferences("brem_lite_preferences", MODE_PRIVATE)
        val savedLanguage = preferences.getString("app_lang", null)
        if (savedLanguage == "sw" || savedLanguage == "en") {
            val currentLocale = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                .substringBefore(",").substringBefore("-")
            if (currentLocale != savedLanguage) {
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(savedLanguage)
                )
            }
            openMain()
            return
        }

        setContentView(R.layout.activity_welcome)
        val rowSwahili = findViewById<View>(R.id.rowSwahili)
        val rowEnglish = findViewById<View>(R.id.rowEnglish)
        val checkSwahili = findViewById<TextView>(R.id.checkSwahili)
        val checkEnglish = findViewById<TextView>(R.id.checkEnglish)
        val continueButton = findViewById<Button>(R.id.btnContinue)

        fun refreshSelection() {
            val swSelected = selectedLanguage == "sw"
            val enSelected = selectedLanguage == "en"
            rowSwahili.setBackgroundResource(
                if (swSelected) R.drawable.bg_language_selected else R.drawable.bg_language_unselected
            )
            rowEnglish.setBackgroundResource(
                if (enSelected) R.drawable.bg_language_selected else R.drawable.bg_language_unselected
            )
            checkSwahili.text = if (swSelected) "✓" else "○"
            checkEnglish.text = if (enSelected) "✓" else "○"
            checkSwahili.setTextColor(getColor(if (swSelected) R.color.brem_green else R.color.brem_disabled))
            checkEnglish.setTextColor(getColor(if (enSelected) R.color.brem_green else R.color.brem_disabled))
            continueButton.isEnabled = selectedLanguage != null
            continueButton.setBackgroundResource(
                if (continueButton.isEnabled) R.drawable.bg_continue_gradient
                else R.drawable.bg_continue_disabled
            )
        }

        rowSwahili.setOnClickListener {
            selectedLanguage = "sw"
            refreshSelection()
        }
        rowEnglish.setOnClickListener {
            selectedLanguage = "en"
            refreshSelection()
        }
        continueButton.setOnClickListener {
            val language = selectedLanguage ?: return@setOnClickListener
            preferences.edit().putString("app_lang", language).apply()
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
            openMain()
        }
    }

    private fun openMain() {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
        )
        finish()
    }
}