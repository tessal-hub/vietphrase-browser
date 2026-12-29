package com.vietphrase.browser.browser

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.WebView

class VpWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    var onAddNameRequested: (() -> Unit)? = null

    private val addNameItemId = View.generateViewId()

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        if (callback == null) return super.startActionMode(null)
        return super.startActionMode(wrapCallback(callback))
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (callback == null) return super.startActionMode(null, type)
        val wrapped = if (callback is ActionMode.Callback2) {
            wrapCallback2(callback)
        } else {
            wrapCallback(callback)
        }
        return super.startActionMode(wrapped, type)
    }

    private fun injectMenuItem(menu: Menu?) {
        if (menu == null) return
        if (menu.findItem(addNameItemId) == null) {
            val item = menu.add(Menu.NONE, addNameItemId, 0, "Thêm Name")
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
    }

    private fun wrapCallback(original: ActionMode.Callback): ActionMode.Callback {
        return object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                val ok = original.onCreateActionMode(mode, menu)
                if (ok) injectMenuItem(menu)
                return ok
            }

            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                val res = original.onPrepareActionMode(mode, menu)
                injectMenuItem(menu)
                return res
            }

            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
                if (item?.itemId == addNameItemId) {
                    onAddNameRequested?.invoke()
                    mode?.finish()
                    return true
                }
                return original.onActionItemClicked(mode, item)
            }

            override fun onDestroyActionMode(mode: ActionMode?) {
                original.onDestroyActionMode(mode)
            }
        }
    }

    private fun wrapCallback2(original: ActionMode.Callback2): ActionMode.Callback2 {
        return object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                val ok = original.onCreateActionMode(mode, menu)
                if (ok) injectMenuItem(menu)
                return ok
            }

            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                val res = original.onPrepareActionMode(mode, menu)
                injectMenuItem(menu)
                return res
            }

            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
                if (item?.itemId == addNameItemId) {
                    onAddNameRequested?.invoke()
                    mode?.finish()
                    return true
                }
                return original.onActionItemClicked(mode, item)
            }

            override fun onDestroyActionMode(mode: ActionMode?) {
                original.onDestroyActionMode(mode)
            }

            override fun onGetContentRect(mode: ActionMode?, view: View?, outRect: Rect?) {
                original.onGetContentRect(mode, view, outRect)
            }
        }
    }
}
