# 模拟考试全题型与保存验收（2026-12-08）

## 本次行为

- 组卷支持单选、多选、判断、填空、连线，沿用考试题量及题序/选项随机设置。
- 填空判分复用 `AnswerMatcher`，支持题库明确给出的任一可接受答案，大小写、空白和展示标点规则与日常练习一致。
- 首页点击「模拟考试」可选择「继续考试」（有未完成记录时）、「开始新考试」、「考试记录」。开始新考试仍保留之前的记录，可从记录页继续。
- 切题、跳题、退出、进入后台与 Activity 状态保存时保存考试作答及位置。部分连线也保存；连线未完成仍计入未作答。
- 历史记录按开始时间倒序，未完成记录继续作答，已交卷记录打开既有成绩/逐题解析页。交卷后不再作为默认续考记录。
- 新考试复用现有题目快照编码，冻结题干、选项、标准答案、连线关系、解析及图片引用，避免后续题库编辑改变考试内容。原有旧记录继续读取，没有快照的旧记录仍依赖现有题库内容。
- 修复完整连线误入结果页「未作答」筛选的问题；填空纠错追加可接受答案、保留现有答案，拒绝清理后为空的作答，历史分数不变。
- 考试仍存放于现有 `mock_exam_attempts`；现有完整备份与学习记录清理已覆盖该存储。快照保存图片引用，不复制图片文件。

## 验证

- 隔离构建目录：`artifacts/mock-exam-build`；使用本地 JBR 17/Gradle 8.10.2，以 `AIQUIZ_CI_UNSIGNED=true` 构建，未修改版本号或生产签名。
- `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain` 成功。
- 单元测试：244 项，243 通过、1 项原有跳过、0 失败。新增覆盖五题型组卷、填空规范化/多答案判分、部分连线和位置序列化、交卷后答案锁定、题目快照、旧 JSON 兼容、真实存储接口的恢复指针与历史隔离。
- Lint：0 错误、166 条警告。
- 独立 Android 15/API 35、360dp 模拟器 `emulator-5582`，测试 APK 仅使用本地调试签名。
- `MockExamFlowTest` 最终版通过：填空输入 → 部分连线 → Activity 重建 → 退出 → 无 attempt ID 重新进入恢复 → 完成连线并交卷 → 成绩保存 → 已完成连线不出现在未作答筛选 → 点击历史行实际打开成绩页。测试数据使用本地固定题目，无模型请求。
- 测试结果：`artifacts/mock-exam-emulator/instrumentation-results.txt`；首页实际点击菜单与记录页截图：`menu.png`、`history.png`，对应 UI 树也在同目录。
- 代码审查发现的空填空候选答案问题已修复；Android 生命周期、历史跳转与数据迁移复核通过。

## 后续验收

- 真实手机检查填空键盘、连线拖动/展开工作区，返回首页/后台后继续考试及历史解析。
- 完整备份导出/恢复后再次核对未完成考试和历史记录。存储已纳入既有备份，本次未额外做真机 ZIP 往返。
- 原有用户文件与浏览器扩展未修改。

## 正式发布

- 源码提交 `fa41be400508e3911ac527f7e59e4b68eb1e37ce` 已推送 main，版本 `1.1.19 / code 30`。
- 云端质量检查 `48000059022` 成功；正式发布 `48000387989` 第一次因 Maven HTTP 429 下载依赖失败，第二次通过签名构建、测试、Lint 与发布校验，2026-12-08 06:20:49 UTC 发布完成。
- [Release v1.1.19](https://github.com/zhixiao113/AIQuizLite-AS/releases/tag/v1.1.19) 公开 APK 已重新下载并由 SDK 验证：包名 `com.example.aiquizlite`，版本 `1.1.19 / 30`，原签名 `6973568484920238d35d94425c70601210ca2eaf7e728326785b66fb7e9576c8`。
- APK 大小 `5,108,086` 字节；SHA-256 `376c2735dce6f3db5940ec5d8f2727ee022d06e65865d8cb4c2feba3eb4b876d`，与公开 manifest 一致。
- 更新通道提交 `0836f33e4d1d247689d2e674a1d5c3cb4e99b4a1`：stable/highest `30`、previous `29`；公开 stable.json 与 state.json、Release manifest 一致。publicationId `679c82a6d2764d82b2ac53d3e03663a6`。
- 公开 APK、manifest、通道快照与发布报告保存在 `artifacts/cloud-verified-v30/`。真机与备份往返验收仍按上面的后续事项执行。
