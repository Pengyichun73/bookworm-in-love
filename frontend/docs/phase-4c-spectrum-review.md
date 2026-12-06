# 4C：可选频谱审查与降级

日期：2026-12-06。本阶段按路线图允许的降级路径收口：已完成源码审查、播放器能力边界及页面不可用提示，**未启用真实频谱、未创建分析节点、未绘制频谱 Canvas**。不将降级称作频谱功能已验收。

## 源码证据

| 位置 | 已确认行为 | 无法据此确认的事项 |
| --- | --- | --- |
| `service-album/PlaybackService.resolve` | 先检查声音/专辑及收听权限，再返回数据库 mediaUrl | 该 URL 的最终音频响应、重定向、CORS 或 Web Audio 兼容性 |
| `frontend/src/utils/media.ts` | 仅重写已有固定媒体地址前缀，受 VITE_MEDIA_BASE_URL 控制 | 所有音源都变为当前页面同源；其他 VOD 地址也被代理 |
| `public-access/routes.mjs` | `/media/tingshu/` 允许 GET/HEAD，转至原 MinIO 路径 | 外部 VOD 音源也走此路径；当前部署的对象响应符合分析要求 |
| `public-access/origin.mjs` | 媒体请求不传业务 Token，流式透传上游响应 | 实际源文件、响应类型、身份网关/代理链在浏览器中的最终行为 |
| `public-access/worker.mjs` | 受 Access 保护，代理响应并限制跨来源重定向 | 站外播放 URL 的跨域分析权限；源码等于线上配置已生效 |
| `stores/player.ts` | 唯一 Audio，未设置 crossOrigin；直接赋经鉴权返回的媒体地址 | 可直接接 MediaElementAudioSourceNode 而无静音或播放回归 |

以上只读取源码，不访问数据库、远程音频、Cloudflare 配置或浏览器，不下载全音频、不发送 HEAD/Range 兼容探测。当前“跨域未验证”不是“已证实所有音源不支持”。

## 决策

Web Audio 将媒体元素接入音频图后，普通播放可用不等于分析也可用。未验证的跨域媒体可能得到静音分析结果；设置 crossOrigin 又可能改变原请求的凭据/CORS 行为。已有 Access 保护也不能被视作支持匿名 CORS 的证明。

因此本阶段：

- 不创建 AudioContext、MediaElementAudioSourceNode、AnalyserNode 或第二个 Audio。
- 不修改当前 Audio 的 crossOrigin、src、音量路由、鉴权请求、媒体代理和 Access 规则。
- 不以无声/全零采样判定权限，不使用随机数据、播放进度或装饰动画冒充频谱。
- 不增加音源代理、频谱开关、持久化启用偏好、图表库、音频解码依赖或整文件下载。
- 原有黑胶等场景仍是明确的装饰性效果，与频谱能力分开。

## 本轮代码

`utils/spectrumCapability.ts` 提供纯能力分类，所有分支均为 available=false：

| 状态 | 依据 |
| --- | --- |
| no-source | 尚无当前已载入音源 |
| unsupported | 当前浏览器未暴露标准 AudioContext；不会尝试私有兼容实现 |
| external-unverified | 解析后的媒体入口与当前页面不同源，分析权限未验证 |
| same-origin-unverified | 入口同源，但实际响应与重定向链尚无运行证据 |
| invalid-source | 不是本轮可审查的 HTTP(S) 地址、含 URL 用户信息，或地址无法解析 |

播放器仅在原 assignSource 完成或 clearPlayback 时更新分类，向组件暴露状态和说明，不暴露 URL、签名查询参数、Token 或账户信息。当前加载/身份逻辑不因此改变。

`ListeningSpectrum.vue` 放在原详情/沉浸舞台内，以原生内联 details 展示“频谱暂不可用”及原因；它不是弹窗，不额外接管焦点、Escape 或滚动锁。查看非当前声音时不会拿另一首的分类冒充当前详情。无频谱时不创建空 Canvas、采样循环或动画占位。

## 后续启用条件

真实分析仍待后续单独授权的运行验收，不能通过新增一个环境变量自行宣称满足：

1. 选择实际经过当前鉴权链的样本，确认浏览器最终媒体来源、必要响应与重定向行为；外部音源需核对 CORS/凭据要求及音源方许可，不关闭安全限制。
2. 确认接入主 Audio 不破坏普通播放、暂停/恢复、签名换源、跨账号清源、移动端用户手势或 MediaSession；禁止用另一个播放器偷偷分析。
3. 满足条件后再实现受控分析节点和局部 Canvas，默认关闭、用户显式开启；明确一个媒体元素只绑定一次来源节点，停止显示也不能断开唯一有声输出路径。
4. 对暂停、后台、关闭、reduced-motion、组件卸载及账号切换清理采样/绘制，并测量开销；无法可靠退回原输出时保持本阶段降级，不强行连接。

这些是后续启用的验收条件，本轮未实现或宣称通过。

## 验证与发布状态

前端 TypeScript 类型检查、Vite 生产构建及差异检查通过。静态核对纯分类函数不发网络请求、未添加第二个 Audio/AudioContext/分析节点、源码不输出播放 URL、清源复位以及原播放地址不变。

未新增、修改或运行自动化测试，未真实播放、采样、探测媒体跨域、操作云端配置、重启容器/服务、提交、推送或部署。当前交付是计划允许的诚实降级，不是已上线的频谱播放器。

下一阶段：5A——收藏馆多视图，等待用户推进；5B 未启动。
