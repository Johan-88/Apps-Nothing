package com.perfillibre;

import android.app.Activity;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager.Authenticators;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.widget.Toast;

/** Pide la huella (o el PIN) y muestra el perfil. Si ya se ve, lo oculta. */
public class UnlockActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Flag.read(this)) {
            send(Flag.ACTION_HIDE);
            finish();
            return;
        }
        if (state != null) return;
        new BiometricPrompt.Builder(this)
                .setTitle(getString(R.string.app_name))
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG | Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(new CancellationSignal(), getMainExecutor(),
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                                send(Flag.ACTION_SHOW);
                                finish();
                            }

                            @Override
                            public void onAuthenticationError(int code, CharSequence message) {
                                Toast.makeText(UnlockActivity.this, message, Toast.LENGTH_SHORT).show();
                                finish();
                            }
                        });
    }

    private void send(String action) {
        sendBroadcast(new Intent(action).setPackage("android"));
    }
}
