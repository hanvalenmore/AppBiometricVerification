package com.example.appbiometricverification

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

class LoginActivity : Activity() {

    private lateinit var authManager: LocalAuthManager

    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var tvLoginStatus: TextView

    private lateinit var btnLogin: Button
    private lateinit var btnCreateAccount: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_login)

        authManager = LocalAuthManager(this)

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        tvLoginStatus = findViewById(R.id.tvLoginStatus)

        btnLogin = findViewById(R.id.btnLogin)
        btnCreateAccount = findViewById(R.id.btnCreateAccount)

        btnLogin.setOnClickListener {
            login()
        }

        btnCreateAccount.setOnClickListener {
            createAccount()
        }

        if (authManager.isAccountCreated()) {
            tvLoginStatus.text = "Ingresa tus datos para continuar."
        } else {
            tvLoginStatus.text = "Crea una cuenta para comenzar."
        }
    }

    private fun createAccount() {

        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()

        if (username.isEmpty() || password.isEmpty()) {
            tvLoginStatus.text = "Completa todos los campos."
            return
        }

        when (authManager.createAccount(username, password)) {

            LocalAuthManager.CreateAccountResult.CREATED -> {
                tvLoginStatus.text =
                    "Cuenta creada correctamente. Ahora inicia sesión."

                etPassword.text.clear()
            }

            LocalAuthManager.CreateAccountResult.ALREADY_EXISTS -> {
                tvLoginStatus.text =
                    "Ya existe una cuenta. Inicia sesión."
            }

            LocalAuthManager.CreateAccountResult.INVALID_INPUT -> {
                tvLoginStatus.text =
                    "El usuario debe tener al menos 3 caracteres y la contraseña 8."
            }

            LocalAuthManager.CreateAccountResult.ERROR -> {
                tvLoginStatus.text =
                    "No se pudo crear la cuenta. Inténtalo nuevamente."
            }
        }
    }

    private fun login() {

        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()

        if (username.isEmpty() || password.isEmpty()) {
            tvLoginStatus.text = "Ingresa tu usuario y contraseña."
            return
        }

        when (val result = authManager.authenticate(username, password)) {



            LocalAuthManager.AuthResult.Success -> {

                tvLoginStatus.text = "Acceso correcto."

                val consentManager = ConsentManager(this)

                if (consentManager.hasAccepted(username)) {

                    val intent = Intent(this, MainActivity::class.java)
                    intent.putExtra("USERNAME", username)

                    startActivity(intent)
                    finish()

                } else {

                    val intent = Intent(this, ConsentActivity::class.java)
                    intent.putExtra("USERNAME", username)

                    startActivity(intent)
                    finish()
                }
            }



            LocalAuthManager.AuthResult.NoAccount -> {
                tvLoginStatus.text =
                    "Primero debes crear una cuenta."
            }

            LocalAuthManager.AuthResult.Error -> {
                tvLoginStatus.text =
                    "Ocurrió un error al verificar tus datos."
            }

            is LocalAuthManager.AuthResult.Invalid -> {
                tvLoginStatus.text =
                    "Datos incorrectos. Intentos restantes: ${result.attemptsRemaining}"
            }

            is LocalAuthManager.AuthResult.Locked -> {

                val seconds = (result.remainingMillis + 999) / 1000

                tvLoginStatus.text =
                    "Acceso bloqueado temporalmente. Espera $seconds segundos."
            }
        }

        etPassword.text.clear()
    }
}
