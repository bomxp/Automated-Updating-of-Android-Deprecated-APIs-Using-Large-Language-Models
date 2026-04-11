package com.example.app

import android.app.Activity
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Bundle
import android.view.View

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Deprecated API: Resources.getColor(int) - deprecated since API 23
        val primaryColor = resources.getColor(R.color.primary)
        val secondaryColor = resources.getColor(R.color.secondary)

        // Deprecated API: Resources.getDrawable(int) - deprecated since API 22
        val icon = resources.getDrawable(R.drawable.ic_launcher)

        // Deprecated API: View.setBackgroundDrawable(Drawable) - deprecated since API 16
        val rootView = findViewById<View>(android.R.id.content)
        rootView.setBackgroundDrawable(icon)
    }

    private fun checkNetwork() {
        // Deprecated API: ConnectivityManager.getActiveNetworkInfo() - deprecated since API 29
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkInfo = cm.getActiveNetworkInfo()
        val isConnected = networkInfo?.isConnected == true
        println("Network connected: $isConnected")
    }
}
