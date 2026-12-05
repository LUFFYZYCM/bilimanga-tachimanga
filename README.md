# 哔哩漫画 · Tachimanga iOS

独立的 Tachimanga 扩展源码项目，仅面向哔哩漫画网站：

- 站点：https://www.bilimanga.net
- 扩展显示名：哔哩漫画
- 语言：简体中文（zh）
- 功能：热门、最近更新、关键词搜索、漫画详情、章节目录和章节图片

## 实现说明

本项目从头编写站点解析逻辑，不把旧 APK 改名为 JAR，也不直接复制旧扩展实现。构建时使用 Keiyoushi 的公开扩展构建工具链提供 Tachimanga/Mihon 兼容 API。

站点可能根据访问环境要求验证码、限制图片加载或调整页面结构。扩展不会绕过登录、验证码或其他访问控制；遇到此类情况会显示错误信息。

## 构建与验证

GitHub Actions 会检出本仓库及 Keiyoushi 构建环境，把本仓库的 `extension/` 模块放入构建树并执行 release 构建。成功后上传 APK/JAR 构建工件。

CI 构建成功不等于已在 iPhone/iPad 上实测。当前仓库尚未配置专用发布签名证书，也尚未发布可直接添加到 Tachimanga 的 `index.pb`。因此，在发布索引和签名完成前，请勿把下方预期地址当成可用仓库源。

预期索引地址：
`https://raw.githubusercontent.com/LUFFYZYCM/bilimanga-tachimanga/main/index.pb`

## 许可证

Apache-2.0。漫画内容版权归原作者及相关权利人所有，请支持正版。
