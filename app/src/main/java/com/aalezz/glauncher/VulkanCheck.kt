package com.aalezz.glauncher

import android.content.Context
import android.content.pm.PackageManager

object VulkanCheck {
    /** VK_MAKE_VERSION(1, 1, 0) */
    private const val VULKAN_1_1 = 0x401000

    fun supportsVulkan11(ctx: Context): Boolean =
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_1)

    fun supportsVulkan(ctx: Context): Boolean =
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
}
