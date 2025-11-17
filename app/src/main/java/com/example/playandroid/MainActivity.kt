package com.example.playandroid

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.appcompat.app.AppCompatActivity
import com.example.playandroid.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // 1. 注册 Activity Result Launcher
    private val selectVideoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            val intent = Intent(this, VideoPlayerActivity::class.java).apply {
                putExtra("VIDEO_URI", it.toString())
            }
            startActivity(intent)
        }
    }

    // 2. onCreate 函数是 Activity 的生命周期方法，必须在类的顶层
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

//        // 3. 为按钮设置点击监听器
//        binding.openGalleryBtn.setOnClickListener {
//            openGallery()
//        }
        binding.openGalleryBtn.setOnClickListener {
            selectVideoLauncher.launch("video/*")
        }
    }

//    // 4. openGallery 函数也应该在类的顶层
//    private fun openGallery() {
//        val intent = Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
//        pickVideoLauncher.launch(intent)
//    }



}