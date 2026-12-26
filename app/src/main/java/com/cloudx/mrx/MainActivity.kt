package com.cloudx.mrx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.cloudx.mrx.ui.CloudXApp
import com.cloudx.mrx.ui.theme.CloudXTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CloudXTheme {
                CloudXApp()
            }
        }
    }
}