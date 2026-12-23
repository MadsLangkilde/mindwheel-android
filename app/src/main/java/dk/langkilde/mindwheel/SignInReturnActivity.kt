package dk.langkilde.mindwheel

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Where the sign-in tab is sent once the page's answer reached the phone (`mindwheel://signin`). Bringing
 * [MainActivity] forward with CLEAR_TOP closes the Custom Tab above it in the app's task, so the app comes back by
 * itself, showing how the sign-in went.
 */
class SignInReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
