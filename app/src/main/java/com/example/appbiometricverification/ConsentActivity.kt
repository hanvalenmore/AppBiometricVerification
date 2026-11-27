
package com.example.appbiometricverification

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.Toast

class ConsentActivity : Activity() {

    private lateinit var consentManager: ConsentManager
    private lateinit var cbConsent: CheckBox
    private lateinit var btnAcceptConsent: Button
    private lateinit var btnDeclineConsent: Button

    private var username: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_consent)

        username = intent.getStringExtra("USERNAME") ?: ""

        if (username.isBlank()) {
            finish()
            return
        }

        consentManager = ConsentManager(this)

        cbConsent = findViewById(R.id.cbConsent)
        btnAcceptConsent = findViewById(R.id.btnAcceptConsent)
        btnDeclineConsent = findViewById(R.id.btnDeclineConsent)

        // Comprobar si ya existe una aceptación
        if (consentManager.hasAccepted(username)) {
            openMainActivity()
            return
        }

        // Habilitar el botón solamente si se marca la casilla
        cbConsent.setOnCheckedChangeListener { _, isChecked ->
            btnAcceptConsent.isEnabled = isChecked
        }

        // Aceptar consentimiento
        btnAcceptConsent.setOnClickListener {

            if (cbConsent.isChecked) {

                consentManager.saveAcceptance(username)

                Toast.makeText(
                    this,
                    "Consentimiento registrado",
                    Toast.LENGTH_SHORT
                ).show()

                openMainActivity()
            }
        }

        // Rechazar consentimiento
        btnDeclineConsent.setOnClickListener {

            Toast.makeText(
                this,
                "No aceptaste el consentimiento",
                Toast.LENGTH_SHORT
            ).show()

            val intent = Intent(this, LoginActivity::class.java)

            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK

            startActivity(intent)
            finish()
        }
    }

    private fun openMainActivity() {

        val intent = Intent(this, MainActivity::class.java)

        intent.putExtra("USERNAME", username)

        startActivity(intent)
        finish()
    }
}
