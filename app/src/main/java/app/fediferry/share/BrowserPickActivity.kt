/*
 * FediFerry — share a meme screenshot straight to Mastodon.
 * Copyright (C) 2026 Jasper Ramthun
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package app.fediferry.share

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import app.fediferry.R
import app.fediferry.i18n.AppLocale
import app.fediferry.module.Modules

/**
 * Takes over the post open in the browser tab [open] started. The browser adds
 * the address of the page in view to the tap; a post's goes on as an ordinary
 * share, any other page is answered with a word on what to do.
 */
class BrowserPickActivity : ComponentActivity() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = intent.dataString.orEmpty()
        val post = Modules.pages().firstNotNullOfOrNull { it.postLink(page) }
        if (post == null) {
            Toast.makeText(applicationContext, getString(R.string.sources_browser_no_post), Toast.LENGTH_LONG).show()
        } else {
            val mode = ShareMode.fromName(intent.getStringExtra(ShareMode.EXTRA)) ?: ShareMode.COMPOSE
            startActivity(
                Intent(this, ShareReceiverActivity::class.java)
                    .setAction(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, post)
                    .putExtra(ShareMode.EXTRA, mode.name),
            )
        }
        finish()
    }

    companion object {
        /**
         * Opens [url] in a browser tab with a button that makes a draft of the
         * post in view and opens it, and a menu entry that only keeps it, to
         * read on. False when there is no browser.
         */
        fun open(context: Context, url: String): Boolean {
            val edit = context.getString(R.string.sources_browser_edit)
            val icon = ContextCompat.getDrawable(context, R.drawable.ic_to_draft)!!.toBitmap()
            val tab = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setActionButton(icon, edit, pick(context, ShareMode.COMPOSE), true)
                .addMenuItem(edit, pick(context, ShareMode.COMPOSE))
                .addMenuItem(context.getString(R.string.sources_browser_keep), pick(context, ShareMode.SAVE_FOR_LATER))
                .build()
            // Named, or the platform's own app would take the address.
            tab.intent.setPackage(CustomTabsClient.getPackageName(context, null))
            // A task of its own: opening the draft then leaves the place on the page alone.
            tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { tab.launchUrl(context, url.toUri()) }.isSuccess
        }

        private fun pick(context: Context, mode: ShareMode): PendingIntent {
            val intent = Intent(context, BrowserPickActivity::class.java)
                .putExtra(ShareMode.EXTRA, mode.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Mutable, as the browser has to fill in the address; the target is fixed.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else null
            return PendingIntent.getActivity(context, mode.ordinal, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable, options)
        }
    }
}
