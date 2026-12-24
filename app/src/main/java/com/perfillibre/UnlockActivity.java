package com.perfillibre;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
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
        // La primera vez hay que permitir las notificaciones para el aviso
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !askedPermission()) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
            return;
        }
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

    private boolean askedPermission() {
        return getSharedPreferences("app", MODE_PRIVATE).getBoolean("asked", false);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("asked", true).apply();
        finish();
    }

    private void send(String action) {
        sendBroadcast(new Intent(action).setPackage("android"));
    }
}
