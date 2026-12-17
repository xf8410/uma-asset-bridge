# 启动 / 标题画面逆向记录（v0.20）

## 官方启动流程

日服客户端启动时并不是多张静态图片轮播：`assets/PreinResource/` 预装资源里只有一条标题动画
`Movie/m/Title/title_movie_02.usm` 与标题 BGM `Sound/b/snd_bgm_title_02.{acb,awb}`。
所谓「好几张图连续闪过去」就是 `title_movie_02` 这一条 33 秒快切 PV（约 17 个镜头/秒），
720×1600、24fps、H.264 High@3.2、总帧数 801、时长 33.3736s、视频码率 ~8.56Mbps、**不含音频流**。
播放结束后进入静态标题 KV + `TAP TO START`，标题 BGM 独立循环播放。

## USM 解密与解封装

- 文件：`assets/PreinResource/Movie/m/Title/title_movie_02.usm`（35,746,816 B，CRID/USM 容器，`@UTF`/`@SFV` chunk）
- 加密：USM 流加密（Sofdec2），官方流密钥 `0x0000450D608C479F`
- 解密（cricodecs 1.2.0）：
  ```
  cricodecs title_movie_02.usm --key 0x0000450D608C479F -o title.h264
  ffmpeg -f h264 -i title.h264 -c copy -movflags +faststart app/app/src/main/assets/ui/title_movie.mp4
  ```
  输出 H.264 ES 35,705,469 B，直接 `-c copy` 无损封装，不重编码。

## 标题 BGM 解码

- `snd_bgm_title_02.acb`（7840 B）+ `snd_bgm_title_02.awb`（2,592,800 B），单条 HCA 流式波形，波形循环
- 使用同一流密钥解密：
  ```
  cricodecs snd_bgm_title_02.acb --key 0x0000450D608C479F -o bgm.wav   # 48kHz / 16bit / stereo / 107.99s
  ffmpeg -i bgm.wav -c:a libvorbis -q:a 5 app/app/src/main/assets/ui/title_bgm.ogg
  ```

## 标题 KV 尺寸

- 原 `assets/ui/home_kv.jpg`：1080×2378，其中第 0–117 行（118px）为纯黑（0,0,0），有效内容为 y=118..2377（1080×2260）
- v0.20 裁掉纯黑条得到 `assets/ui/title_kv.jpg`（1080×2260），渲染时按图片真实宽高比做 cover 适配
  （不再套用 `display_list.json` 的 1080×1920 设计尺寸，避免在 1080×2378 屏上放大 1.238× 裁掉两侧 128px）

## 客户端实现

- `title_movie.mp4`：`TextureView` + `MediaPlayer`，`TextureView.setTransform(Matrix)` 做 720:1600 center-crop；
  播放结束 / 点屏跳过 / 解码失败 → 350ms 淡出视频层，显示 `title_kv.jpg` + `TAP TO START`
- `title_bgm.ogg`：独立 `MediaPlayer` 循环播放，点 `TAP TO START` 进主页时停止；onPause 暂停、onResume 续播
- 标题页点按沿用既有逻辑：`renderer.screen = 1` 进入 3D 大厅主页


## 官方实现方式（已确认 / 推断）

- 已确认：官方客户端是 Unity + CRIWARE（Sofdec2）体系，`PreinResource` 里预装的启动动画就是一条 `title_movie_02.usm`；
  视频流为 H.264 720×1600 24fps、无音轨；音频是独立的 HCA 流 `snd_bgm_title_02.acb/awb`，需要流密钥。
- 已确认：USM 的加密是流密钥（stream key），同一把 `0x0000450D608C479F` 也能解 `snd_bgm_title_02` 的 HCA。
- 推断（尚未从官方标题 prefab 验证）：官方由 CRIWARE MoviePlayer 在 Unity 的同一个图形上下文里播放 USM，
  标题 UI（KV + TAP TO START）在 asset bundle 的标题 prefab 里；因为都走 Unity 渲染，官方不会出现 Android
  `TextureView` 与 `GLSurfaceView` 两个 native Surface 叠加的问题。

## v0.21 崩溃修复

- 启动动画播放期间 `glView` 设为 GONE（不创建 GL Surface），播完/跳过后先隐藏 `movieView` 再显示 `glView`
- `Surface` 由字段 `movieSurface` 强引用，所有释放操作 post 到主线程，不在 MediaPlayer 回调内同步 release
- BGM 改 `prepareAsync()`，所有回调加 Throwable 保护；加入 `boot_guard` 崩溃守卫
