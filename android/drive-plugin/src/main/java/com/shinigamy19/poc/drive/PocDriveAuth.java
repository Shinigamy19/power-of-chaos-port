package com.shinigamy19.poc.drive;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.auth.api.identity.AuthorizationClient;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;

import org.godotengine.godot.Godot;
import org.godotengine.godot.plugin.GodotPlugin;
import org.godotengine.godot.plugin.SignalInfo;
import org.godotengine.godot.plugin.UsedByGodot;

import java.util.Collections;
import java.util.Set;

/**
 * Autorizacion de Google Drive para el launcher: pide el permiso drive.file con el cliente
 * de autorizacion de Google Play Services y entrega el token de acceso a cloud_sync.gd.
 *
 * El contrato con GDScript es authorize(peticion, interactivo, token_rechazado),
 * cancelAuthorization(peticion) y la senal authorization_result(peticion, token, error).
 * La pantalla de consentimiento se resuelve en onMainActivityResult; en segundo plano
 * nunca se muestra UI y se responde consent_required.
 *
 * Mantenimiento (Google Cloud Console): cliente OAuth de tipo "Android" con el paquete de
 * la app y la huella SHA-1 del certificado que firma el APK; el mismo proyecto que el
 * cliente de escritorio para que drive.file vea la misma carpeta. Si la pantalla de
 * consentimiento esta en modo prueba, la cuenta del jugador debe estar entre los usuarios
 * de prueba.
 */
public final class PocDriveAuth extends GodotPlugin {
    private static final String TAG = "PocDriveAuth";
    private static final String DRIVE_FILE = "https://www.googleapis.com/auth/drive.file";
    private static final Scope DRIVE_SCOPE = new Scope(DRIVE_FILE);
    /** Base del requestCode con el que se reconoce la vuelta del consentimiento. */
    private static final int CONSENT_BASE = 8192;
    private static final long FOREGROUND_TIMEOUT_MS = 120_000;
    private static final long BACKGROUND_TIMEOUT_MS = 30_000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private int activeRequest;
    private int consentRequest;
    private Runnable timeoutTask;
    /** Reintentos que quedan para un status_8 (INTERNAL_ERROR) de Play Services. */
    private int retriesLeft;

    public PocDriveAuth(Godot godot) {
        super(godot);
    }

    @Override
    public String getPluginName() {
        return "PocDriveAuth";
    }

    @Override
    public Set<SignalInfo> getPluginSignals() {
        return Collections.singleton(
                new SignalInfo("authorization_result", Integer.class, String.class, String.class));
    }

    /** Pide el token de Drive. rejectedToken (si no esta vacio) se borra antes de reintentar. */
    @UsedByGodot
    public void authorize(final int request, final boolean interactive, final String rejectedToken) {
        final Activity activity = getActivity();
        if (activity == null) {
            ui.post(() -> finish(request, "", "unavailable"));
            return;
        }
        activity.runOnUiThread(() -> start(activity, request, interactive, rejectedToken));
    }

    @UsedByGodot
    public void cancelAuthorization(final int request) {
        final Activity activity = getActivity();
        if (activity != null) {
            ui.post(() -> cancel(activity, request, "cancelled"));
        }
    }

    /** Borra el token cacheado de Play Services (al desvincular o si Drive responde 401). */
    @UsedByGodot
    public void clearToken(final String token) {
        final Activity activity = getActivity();
        if (activity == null || token == null || token.isEmpty()) {
            return;
        }
        activity.runOnUiThread(() -> Identity.getAuthorizationClient(activity)
                .clearToken(ClearTokenRequest.builder().setToken(token).build())
                .addOnFailureListener(error -> Log.i(TAG, "clearToken failed " + error)));
    }

    private void start(Activity activity, int request, boolean interactive, String rejectedToken) {
        if (activeRequest != 0) {
            finish(request, "", "busy");
            return;
        }
        activeRequest = request;
        retriesLeft = interactive ? 1 : 0;
        timeoutTask = () -> cancel(activity, request, "timeout");
        ui.postDelayed(timeoutTask, interactive ? FOREGROUND_TIMEOUT_MS : BACKGROUND_TIMEOUT_MS);
        Log.i(TAG, "authorize req=" + request + " interactive=" + interactive);
        if (rejectedToken.isEmpty()) {
            ask(request, interactive);
        } else {
            Identity.getAuthorizationClient(activity)
                    .clearToken(ClearTokenRequest.builder().setToken(rejectedToken).build())
                    .addOnSuccessListener(ignored -> {
                        if (activeRequest == request) {
                            ask(request, interactive);
                        }
                    })
                    .addOnFailureListener(error -> fail(request, error, interactive));
        }
    }

    /** Pide el token; el consentimiento (si hace falta) se abre en launch(). */
    private void ask(int request, boolean interactive) {
        Activity activity = getActivity();
        if (activity == null) {
            finish(request, "", "unavailable");
            return;
        }
        AuthorizationClient client = Identity.getAuthorizationClient(activity);
        AuthorizationRequest.Builder builder = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(DRIVE_SCOPE));
        if (interactive) {
            builder.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT);
        }
        AuthorizationRequest authorization = builder.build();
        boolean canShowUi = interactive;
        client.authorize(authorization)
                .addOnSuccessListener(result -> {
                    Log.i(TAG, "authorize success req=" + request + " resolution=" + result.hasResolution()
                            + " token=" + (result.getAccessToken() != null && !result.getAccessToken().isEmpty())
                            + " scopes=" + result.getGrantedScopes());
                    if (activeRequest != request) {
                        return;
                    }
                    if (!result.hasResolution()) {
                        deliver(request, result);
                    } else if (!canShowUi) {
                        finish(request, "", "consent_required");
                    } else {
                        launch(activity, request, result);
                    }
                })
                .addOnFailureListener(error -> fail(request, error, interactive));
    }

    /** Abre la pantalla de Google; el resultado vuelve por onMainActivityResult. */
    private void launch(Activity activity, int request, AuthorizationResult result) {
        try {
            consentRequest = CONSENT_BASE + (request & 4095);
            Log.i(TAG, "launch resolution req=" + request + " code=" + consentRequest);
            activity.startIntentSenderForResult(result.getPendingIntent().getIntentSender(),
                    consentRequest, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException error) {
            finish(request, "", "unavailable");
        }
    }

    private void cancel(Activity activity, int request, String error) {
        if (activeRequest != request) {
            return;
        }
        int consent = consentRequest;
        finish(request, "", error);
        if (consent != 0) {
            activity.finishActivity(consent);
        }
    }

    @Override
    public void onMainActivityResult(int requestCode, int resultCode, Intent data) {
        Log.i(TAG, "activity result code=" + requestCode + " result=" + resultCode
                + " data=" + (data != null) + " active=" + activeRequest + " consent=" + consentRequest);
        if (requestCode != consentRequest || activeRequest == 0) {
            return;
        }
        int request = activeRequest;
        Activity activity = getActivity();
        if (activity == null || data == null) {
            finish(request, "", resultCode == Activity.RESULT_CANCELED ? "cancelled" : "unavailable");
            return;
        }
        try {
            AuthorizationResult result = Identity.getAuthorizationClient(activity)
                    .getAuthorizationResultFromIntent(data);
            // Elegir la cuenta puede dejar otra resolucion pendiente (el consentimiento
            // de drive.file): se abre en vez de entregar un resultado sin token. El parseo
            // va primero: Google puede terminar CANCELED con un ApiException util en el
            // Intent (p. ej. status_10 sin cliente OAuth de Android) y ese detalle no debe
            // perderse bajo un "cancelled" generico.
            if (result != null && result.hasResolution()) {
                launch(activity, request, result);
            } else if (result != null && result.getAccessToken() != null
                    && !result.getAccessToken().isEmpty()) {
                deliver(request, result);
            } else {
                finish(request, "", resultCode == Activity.RESULT_CANCELED
                        ? "cancelled" : "consent_required");
            }
        } catch (ApiException error) {
            if (error.getStatusCode() == 12501) { // SIGN_IN_CANCELLED
                finish(request, "", "cancelled");
            } else {
                fail(request, error, true);
            }
        }
    }

    /** Solo sirve un token que cubra drive.file; si falta el permiso hay que pedirlo de nuevo. */
    private void deliver(int request, AuthorizationResult result) {
        String token = result.getAccessToken();
        // getGrantedScopes() devuelve List<String> con las URIs de los scopes (verificado
        // contra play-services-auth 22): la comparacion es por texto, no por objetos Scope.
        java.util.List<String> granted = result.getGrantedScopes();
        Log.i(TAG, "deliver req=" + request + " token=" + (token != null && !token.isEmpty())
                + " scopes=" + granted);
        if (token == null || token.isEmpty() || granted == null || !granted.contains(DRIVE_FILE)) {
            finish(request, "", "consent_required");
            return;
        }
        finish(request, token, "");
    }

    private void fail(int request, Exception error, boolean interactive) {
        if (activeRequest != request) {
            return;
        }
        int status = error instanceof ApiException ? ((ApiException) error).getStatusCode() : 0;
        // status_8 (INTERNAL_ERROR) de Play Services suele ser transitorio: un reintento.
        if (status == 8 && retriesLeft > 0) {
            retriesLeft--;
            Log.i(TAG, "status_8: reintento req=" + request);
            ui.postDelayed(() -> {
                if (activeRequest == request) {
                    ask(request, interactive);
                }
            }, 400);
            return;
        }
        finish(request, "", error instanceof ApiException ? "status_" + status : "unavailable");
    }

    /** Cierra la peticion (si sigue activa) y avisa a GDScript con el resultado. */
    private void finish(int request, String token, String error) {
        Log.i(TAG, "finish req=" + request + " error=" + error
                + " token=" + (token != null && !token.isEmpty()));
        if (activeRequest == request) {
            if (timeoutTask != null) {
                ui.removeCallbacks(timeoutTask);
                timeoutTask = null;
            }
            activeRequest = 0;
            consentRequest = 0;
        }
        emitSignal("authorization_result", request, token, error);
    }
}
