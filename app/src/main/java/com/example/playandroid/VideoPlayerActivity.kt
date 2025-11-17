package com.example.playandroid

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import android.view.WindowInsets
import androidx.annotation.OptIn
import android.content.pm.ActivityInfo


import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.playandroid.databinding.ActivityVideoPlayerBinding
import kotlin.math.abs

class VideoPlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVideoPlayerBinding
    private var exoPlayer: ExoPlayer? = null
    private lateinit var gestureDetector: GestureDetector
    private val handler = Handler(Looper.getMainLooper())

    // 定义常量
    companion object {
        const val FAST_FORWARD_INTERVAL = 15000L // 15秒
        private const val SWIPE_THRESHOLD = 100 // 最小滑动距离阈值
    }

    private lateinit var audioManager: AudioManager
    private var maxVolume: Int = 0
    private var currentVolume: Int = 0
    private var currentBrightness: Float = 0.5f

    // 用于标记当前正在进行的手势类型
    private enum class GestureType { NONE, SEEK, BRIGHTNESS, VOLUME }
    private var currentGesture = GestureType.NONE

    private var isFullscreen = false// 记录当前是否处于全屏状态



    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 可以在这里检查新的屏幕方向
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // 当前是横屏，实现全屏沉浸式效果
            hideSystemUI()
        } else if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            // 当前是竖屏，恢复系统 UI
            showSystemUI()
        }
    }

    // 隐藏系统 UI (状态栏和导航栏)
    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN)
        }
    }

    // 显示系统 UI
    private fun showSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }


    // 1. onCreate 是 Activity 的入口，所有初始化都从这里开始
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityVideoPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideSystemUI() // 初始进入时就设置为全屏

        // 初始化 AudioManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        // 获取当前窗口亮度
        currentBrightness = window.attributes.screenBrightness
        if (currentBrightness < 0) { // -1 代表使用系统默认值
            try {
                // 尝试从系统设置读取
                currentBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
            } catch (e: Settings.SettingNotFoundException) {
                e.printStackTrace()
                currentBrightness = 0.5f // 默认值
            }
        }


        // ★★★ 修改视频URI的获取逻辑 ★★★
        val videoUriString: String? = if (intent?.action == Intent.ACTION_VIEW) {
            // 如果是从“用其他应用打开”启动的，URI在intent.data中
            intent.data?.toString()
        } else {
            // 如果是从我们自己的MainActivity启动的，URI在extra中
            intent.getStringExtra("VIDEO_URI")
        }

        if (videoUriString == null) {
            Toast.makeText(this, "无法加载视频文件", Toast.LENGTH_LONG).show()
            finish() // 如果没有有效的URI，就关闭页面
            return
        }

// ★★★ 从这里开始添加全屏逻辑 ★★★
        binding.playerView.setFullscreenButtonClickListener { isEnterFullscreen ->
            // isEnterFullscreen 会告诉我们用户是想进入全屏 (true) 还是退出全屏 (false)
            if (isEnterFullscreen) {
                // 用户点击了“进入全屏”按钮
                // 1. 隐藏系统状态栏和导航栏，实现真正的全屏
                hideSystemUI() // 直接调用我们已经写好的函数

                // 2. 如果之前不是横屏，强制切换到横屏
                // ▼▼▼ 修改这里 ▼▼▼
                if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                isFullscreen = true
            } else {
                // 用户点击了“退出全屏”按钮
                // 1. 恢复显示系统状态栏和导航栏
                showSystemUI() // 直接调用我们已经写好的函数

                // 2. 如果之前不是竖屏，恢复到竖屏
                // ▼▼▼ 修改这里 ▼▼▼
                if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                isFullscreen = false
            }
        }

        initializePlayer(videoUriString)
        setupGestureDetection()
    }

    // 2. 初始化播放器
    private fun initializePlayer(videoUriString: String) {
//        val videoUriString = intent.getStringExtra("VIDEO_URI")
//        if (videoUriString.isNullOrEmpty()) {
//            Toast.makeText(this, "未选择视频", Toast.LENGTH_SHORT).show()
//            finish()
//            return
//        }

        try {
            exoPlayer = ExoPlayer.Builder(this).build().apply {
                val videoUri = Uri.parse(videoUriString)
                val mediaItem = MediaItem.fromUri(videoUri)
                setMediaItem(mediaItem)
                prepare()
                playWhenReady = true
            }
            binding.playerView.player = exoPlayer
        } catch (e: Exception) {
            Toast.makeText(this, "播放失败: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    // 3. 设置手势检测
    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestureDetection() {
        var newPositionOnSeek = -1L

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            // 双击：暂停/播放
            override fun onDoubleTap(e: MotionEvent): Boolean {
                togglePlayPause()
                return true
            }

            // 单击：显示/隐藏控制栏
            @OptIn(UnstableApi::class)
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (binding.playerView.isControllerFullyVisible) {
                    binding.playerView.hideController()
                } else {
                    binding.playerView.showController()
                }
                return true
            }

            // 长按：2倍速播放
            override fun onLongPress(e: MotionEvent) {
                setPlaybackSpeed(2f)
                showSpeedIndicator("2×⏩\uFE0E")
            }

            // 滑动检测
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (e1 == null) return false

                val deltaX = e2.x - e1.x
                val deltaY = e2.y - e1.y
                val screenWidth = resources.displayMetrics.widthPixels
                val screenHeight = resources.displayMetrics.heightPixels

                // 首次滑动时，判断手势类型
                if (currentGesture == GestureType.NONE) {
                    currentGesture = if (abs(deltaX) > abs(deltaY)) {
                        GestureType.SEEK
                    } else {
                        if (e1.x < screenWidth / 2) GestureType.BRIGHTNESS else GestureType.VOLUME
                    }
                }

                when (currentGesture) {
                    GestureType.SEEK -> {
                        // 横向滑动：快进/快退
                        if (newPositionOnSeek == -1L) {
                            newPositionOnSeek = exoPlayer?.currentPosition ?: 0L
                        }
                        val sensitivity = 0.1
                        val seekAmount = (deltaX * sensitivity).toLong() * 1000
                        val duration = exoPlayer?.duration ?: 0L
                        val targetPosition = (newPositionOnSeek + seekAmount).coerceIn(0, duration)
                        val currentTime = formatTime(targetPosition)
                        val totalTime = formatTime(duration)
                        binding.timeIndicator.text = "$currentTime / $totalTime"
                        binding.timeIndicator.visibility = View.VISIBLE
                    }
                    GestureType.BRIGHTNESS -> {
                        // 左侧纵向滑动：调节亮度
                        val change = -deltaY / screenHeight
                        val newBrightness = (currentBrightness + change).coerceIn(0f, 1f)
                        val lp = window.attributes
                        lp.screenBrightness = newBrightness
                        window.attributes = lp

                        val percentage = (newBrightness * 100).toInt()
                        showVolumeBrightnessIndicator(R.drawable.ic_brightness_medium, "亮度 $percentage%")
                    }
                    GestureType.VOLUME -> {
                        // 右侧纵向滑动：调节音量
                        val change = -deltaY / screenHeight * maxVolume
                        val newVolume = (currentVolume + change).coerceIn(0f, maxVolume.toFloat()).toInt()
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume, 0)

                        val percentage = (newVolume.toFloat() / maxVolume * 100).toInt()
                        showVolumeBrightnessIndicator(R.drawable.ic_volume_up, "音量 $percentage%")
                    }
                    else -> {}
                }
                return true
            }
        })

        binding.playerView.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)

            if (event.action == MotionEvent.ACTION_UP) {
                // 手指抬起，重置所有状态
                resetPlaybackSpeed() // 恢复长按倍速

                if (currentGesture == GestureType.SEEK && newPositionOnSeek != -1L) {
                    // 如果是快进，执行 seek
                    val finalPosition = binding.timeIndicator.text.toString().substringBefore(" /").let { timeStr ->
                        parseTimeToMillis(timeStr)
                    }
                    exoPlayer?.seekTo(finalPosition)
                    newPositionOnSeek = -1L
                }

                // 记录当前的亮度和音量值
                if (currentGesture == GestureType.BRIGHTNESS) {
                    currentBrightness = window.attributes.screenBrightness
                } else if (currentGesture == GestureType.VOLUME) {
                    currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }

                // 重置手势类型
                currentGesture = GestureType.NONE

                // 延迟隐藏所有指示器
                handler.postDelayed({
                    binding.timeIndicator.visibility = View.GONE
                    binding.indicatorVolumeBrightness.visibility = View.GONE
                }, 500)
            }
            true
        }
    }

    // 辅助函数：显示亮度和音量指示器
    private fun showVolumeBrightnessIndicator(iconResId: Int, text: String) {
        binding.indicatorVolumeBrightness.visibility = View.VISIBLE
        binding.indicatorVolumeBrightness.text = text
        binding.indicatorVolumeBrightness.setCompoundDrawablesWithIntrinsicBounds(0, iconResId, 0, 0)
        // 隐藏其他指示器
        binding.timeIndicator.visibility = View.GONE
        binding.speedIndicator.visibility = View.GONE
    }

    // 辅助函数：从 "hh:mm:ss" 或 "mm:ss" 格式的字符串解析出毫秒数
    private fun parseTimeToMillis(timeStr: String): Long {
        val parts = timeStr.split(":")
        var position = 0L
        try {
            if (parts.size == 2) { // mm:ss
                position = (parts[0].toLong() * 60 + parts[1].toLong()) * 1000
            } else if (parts.size == 3) { // hh:mm:ss
                position = (parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toLong()) * 1000
            }
        } catch (e: NumberFormatException) {
            // 解析失败时返回0或记录日志
        }
        return position
    }
    // 4. 播放/暂停
    private fun togglePlayPause() {
        exoPlayer?.let { player ->
            if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
        }
    }

    // 5. 设置播放速度
    private fun setPlaybackSpeed(speed: Float) {
        exoPlayer?.playbackParameters = PlaybackParameters(speed)
    }

    // 6. 恢复正常播放速度
    private fun resetPlaybackSpeed() {
        // 延迟执行以避免与双击冲突
        handler.postDelayed({
            if (exoPlayer?.playbackParameters?.speed != 1f) {
                setPlaybackSpeed(1f)
                hideSpeedIndicator()
            }
        }, 200) // 延迟200毫秒
    }

//    // 7. 快进
//    private fun seekForward() {
//        exoPlayer?.let { player ->
//            val newPosition = player.currentPosition + FAST_FORWARD_INTERVAL
//            player.seekTo(newPosition.coerceAtMost(player.duration))
////            Toast.makeText(this, "快进15秒", Toast.LENGTH_SHORT).show()
//        }
//    }
//
//    // 8. 快退
//    private fun seekBackward() {
//        exoPlayer?.let { player ->
//            val newPosition = player.currentPosition - FAST_FORWARD_INTERVAL
//            player.seekTo(newPosition.coerceAtLeast(0))
////            Toast.makeText(this, "快退15秒", Toast.LENGTH_SHORT).show()
//        }
//    }

    // 9. 显示速度指示器
    private fun showSpeedIndicator(text: String) {
        binding.speedIndicator.text = text
        binding.speedIndicator.visibility = View.VISIBLE
    }

    // 10. 隐藏速度指示器
    private fun hideSpeedIndicator() {
        binding.speedIndicator.visibility = View.GONE
    }

    // 11. Activity 生命周期方法：onPause
    override fun onPause() {
        super.onPause()
        exoPlayer?.pause()
    }

    // 12. Activity 生命周期方法：onDestroy
    override fun onDestroy() {
        super.onDestroy()
        releasePlayer()
    }

    // 13. 释放播放器资源
    private fun releasePlayer() {
        exoPlayer?.release()
        exoPlayer = null
    }

    // 14. 格式化时间
//    @SuppressLint("DefaultLocale")// 忽略默认语言
    private fun formatTime(milliseconds: Long): String {
        val totalSeconds = milliseconds / 1000// 将毫秒转换为秒
        val hours = totalSeconds / 3600// 计算小时数
        val minutes = (totalSeconds % 3600) / 60// 计算分钟数
        val seconds = totalSeconds % 60// 计算秒数
        return if (hours > 0) {// 如果存在小时数，则格式化为HH:mm:ss
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {// 否则，格式化为mm:ss
            String.format("%02d:%02d", minutes, seconds)
        }
    }








}