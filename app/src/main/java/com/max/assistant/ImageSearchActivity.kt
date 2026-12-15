package com.max.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.InputStream

class ImageSearchActivity : ComponentActivity() {

    private companion object {
        const val TAG = "ImageSearchActivity"
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            processSelectedImage(uri)
        } else {
            Log.w(TAG, "No image selected")
            speakAndNotify(applicationContext, "Koi photo select nahi ki gayi Boss!")
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            pickImageLauncher.launch("image/*")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch image picker", e)
            speakAndNotify(applicationContext, "Image picker open nahi ho paya Boss!")
            finish()
        }
    }

    private fun processSelectedImage(uri: Uri) {
        val context = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Save the selected image URI to preferences so that it can be treated as the last captured/analyzed photo
                val prefs = AppPreferences(context)
                prefs.lastCapturedPhotoUri = uri.toString()

                // Load Bitmap from URI
                val inputStream: InputStream? = contentResolver.openInputStream(uri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                if (bitmap != null) {
                    CoroutineScope(Dispatchers.Main).launch {
                        speakAndNotify(context, "Photo mil gayi Boss! Isko analyze karke Google pe search kar rahi hoon.")
                    }

                    val promptQuestion = "Identify the main object, person, landmark, or text in this image, and first write a Google search query for it inside `[QUERY:...]` tag (for example, `[QUERY: Eiffel Tower Paris]`). After that, write a friendly 1-2 sentence explanation in Hinglish about what it is so the user can listen to it. Keep the explanation natural and brief, and do not use any formatting like markdown or bold."

                    CameraVisionManager.analyzeBitmap(
                        context = context,
                        bitmap = bitmap,
                        question = promptQuestion,
                        isScreenshot = false,
                        onResult = { result ->
                            Log.d(TAG, "Analysis result: $result")
                            val queryRegex = Regex("\\[QUERY:(.*?)\\]")
                            val match = queryRegex.find(result)
                            val query = match?.groupValues?.get(1)?.trim() ?: ""
                            val description = result.replace(queryRegex, "").trim()

                            CoroutineScope(Dispatchers.Main).launch {
                                // Speak / inject the description
                                val finalMsg = if (description.isNotEmpty()) description else "Photo search complete ho gayi hai Boss!"
                                speakAndNotify(context, finalMsg)

                                // Launch Google Search
                                if (query.isNotEmpty()) {
                                    GoogleSearchManager.search(context, query)
                                } else {
                                    GoogleSearchManager.search(context, finalMsg.take(100))
                                }
                                finish()
                            }
                        },
                        onError = { err ->
                            Log.e(TAG, "Analysis error: $err")
                            CoroutineScope(Dispatchers.Main).launch {
                                speakAndNotify(context, "Image analysis nahi ho payi Boss: $err")
                                finish()
                            }
                        }
                    )
                } else {
                    CoroutineScope(Dispatchers.Main).launch {
                        speakAndNotify(context, "Photo load nahi ho payi Boss!")
                        finish()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading selected image", e)
                CoroutineScope(Dispatchers.Main).launch {
                    speakAndNotify(context, "Photo select karne mein error aayi Boss!")
                    finish()
                }
            }
        }
    }

    private fun speakAndNotify(context: Context, msg: String) {
        val service = WakeWordService.activeInstance
        if (service != null && service.isGeminiActive()) {
            service.injectReminderMessage(msg)
        } else {
            OfflineTTS.speak(context, msg)
        }
    }
}
