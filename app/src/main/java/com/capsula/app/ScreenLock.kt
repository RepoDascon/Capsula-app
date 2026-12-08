package com.capsula.app

import android.accessibilityservice.AccessibilityService
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Desliga (bloqueia) a tela. No modo Acessibilidade usa a ação do sistema; no modo
 * sobreposição usa o "administrador do dispositivo" com uma única permissão: bloquear a tela.
 */
object ScreenLock {
    fun admin(ctx: Context) = ComponentName(ctx, LockAdmin::class.java)

    fun adminOn(ctx: Context) = try {
        ctx.getSystemService(DevicePolicyManager::class.java).isAdminActive(admin(ctx))
    } catch (_: Exception) {
        false
    }

    /** Há algum jeito de desligar a tela agora? */
    fun available(ctx: Context) = CapsuleService.instance != null || adminOn(ctx)

    fun lock(ctx: Context) {
        val acc = CapsuleService.instance
        if (acc != null && acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return
        if (adminOn(ctx)) {
            try {
                ctx.getSystemService(DevicePolicyManager::class.java).lockNow()
                return
            } catch (_: Exception) {
            }
        }
        Sys.post("INFO", "Não consegui desligar a tela", "Permita em Toques do fone → Desligar a tela")
    }

    /** Tela do sistema para ativar a permissão de bloquear a tela. */
    fun requestIntent(ctx: Context) = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(ctx))
        .putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "Permite que a Cápsula desligue a tela quando você segura o fone nos apps escolhidos. " +
                "É a única permissão usada: bloquear a tela.",
        )
}

/** Administrador do dispositivo só com a política de bloquear a tela. */
class LockAdmin : DeviceAdminReceiver()
