package com.tingxia.app.ximalaya

import io.github.marckuku.listentime.core.model.Quota
import io.github.marckuku.listentime.core.model.XmlyException
import io.github.marckuku.listentime.core.protocol.LoginFailure

object XimalayaErrorMapper {
    fun messageFor(error: Throwable?): String {
        if (error == null) return "操作失败，请稍后重试"
        val xmly = generateSequence(error) { it.cause }
            .firstOrNull { it is XmlyException } as? XmlyException
        if (xmly != null) {
            return messageForCode(xmly.code, (xmly as? LoginFailure)?.upstreamCode)
        }
        return error.message?.takeIf { it.isNotBlank() } ?: "网络异常，请稍后重试"
    }

    fun messageForCode(code: String?, upstreamCode: Int? = null): String = when (code) {
        null -> "操作失败"
        "login_required", "auth_required" -> "该内容需要登录喜马拉雅账号后才能收听"
        "login_expired" -> "喜马拉雅登录已失效，请重新登录或更新凭证"
        "insufficient_quota" -> "当前账号听时余额不足，请先前往「我的 → 喜马拉雅账号」刷新或领取听时"
        "preview_only" -> "该章节仅返回试听片段，请确认账号权限或听时余额"
        "permission_denied" -> "当前账号暂无该内容的访问或播放权限"
        "content_removed" -> "该内容已下架或不存在"
        "rate_limited" -> "喜马拉雅请求过于频繁，请稍后再试"
        "network", "network_error" -> "网络连接失败，请检查网络后重试"
        "http_error" -> "喜马拉雅服务暂时响应异常，请稍后再试"
        "invalid_credentials" -> "凭证格式无效，请粘贴包含 1&_token 与 1&_device 的 Cookie 或 JSON"
        "credential_mismatch" -> "导入的凭证与待恢复账号不一致，请核对 UID 和设备信息"
        "missing_account" -> "未找到对应的喜马拉雅账号"
        "account_mismatch" -> "当前账号已切换，请重试"
        "account_read_failed" -> "账号加密存储读取失败，请重试"
        "account_write_failed" -> "账号加密存储保存失败，请检查设备存储空间"
        "reward_rejected" -> "喜马拉雅拒绝了本次听时领取（可能已达今日上限），领取已暂停"
        "reward_paused" -> "该账号听时领取已暂停，请在确认官方客户端状态后恢复"
        "invalid_mobile" -> "手机号格式不正确，请检查后重试"
        "invalid_code" -> "请输入 4 至 8 位数字短信验证码"
        "sms_cooldown" -> "发送验证码过于频繁，请等待倒计时结束后重试"
        "captcha_reused", "invalid_captcha" -> "安全验证已失效，请重新完成滑动验证"
        "challenge_invalid", "challenge_expired" -> "短信验证码会话已过期，请重新获取验证码"
        "sms_send_rejected" -> upstreamSuffix("发送短信验证码失败", upstreamCode)
        "sms_verify_rejected" -> upstreamSuffix("短信验证码校验失败，请检查验证码是否正确", upstreamCode)
        "quick_login_rejected" -> upstreamSuffix("手机号登录失败，请稍后重试", upstreamCode)
        "nonce_rejected" -> upstreamSuffix("安全令牌获取被拒绝，请稍后重试", upstreamCode)
        "invalid_device" -> "设备标识格式无效，请检查凭证或重新登录"
        "closed" -> "登录会话已关闭，请重新发起登录"
        "invalid_quota" -> "听时余额校验失败，请检查设备系统时间是否准确后重试"
        "invalid_ledger" -> "本地听时账本数据异常，请刷新余额"
        "task_mismatch" -> "下载任务与章节信息不匹配，请重新发起下载"
        "invalid_duration" -> "音频时长参数无效"
        "invalid_speed" -> "倍速参数超出支持范围"
        "confirmation_required" -> "请先确认扣除听时后再继续"
        "confirmation_changed" -> "听时余额已发生变化，请重新确认"
        "invalid_retry" -> "请求重试配置无效"
        "input_too_long" -> "粘贴的内容过长，请仅粘贴喜马拉雅 Cookie 或登录 JSON"
        "empty_comment" -> "评论内容不能为空"
        "usage_uncertain", "uncertain" -> "网络波动导致听时同步状态待确认，请稍后刷新余额"
        "invalid_media", "invalid_paid_media", "invalid_authorization" -> "无法解析该章节的音频播放地址"
        "invalid_encoding" -> "喜马拉雅数据加解密失败，请稍后重试"
        "protocol" -> "喜马拉雅服务响应异常，请稍后重试"
        "invalid_search" -> "搜索关键词无效"
        "invalid_page" -> "分页参数无效"
        "invalid_sort" -> "排序方式无效"
        "invalid_id" -> "无效的喜马拉雅编号"
        "id_mismatch" -> "服务端返回的内容编号不匹配"
        "catalogue_changed" -> "专辑目录正在更新，请刷新重试"
        "invalid_album" -> "专辑信息格式异常，请稍后重试"
        "invalid_catalogue" -> "专辑目录格式异常，请稍后重试"
        "invalid_introduction" -> "专辑简介格式异常，请稍后重试"
        "invalid_similar" -> "相关推荐数据格式异常，请稍后重试"
        "invalid_comments" -> "评论数据格式异常，请稍后重试"
        "invalid_history" -> "云端收听历史数据异常，请稍后重试"
        "invalid_library" -> "云端听库数据异常，请稍后重试"
        "invalid_discovery" -> "发现页数据格式异常，请稍后重试"
        "invalid_browse" -> "分类浏览数据格式异常，请稍后重试"
        "invalid_ranking" -> "排行榜数据格式异常，请稍后重试"
        "invalid_experience" -> "精选推荐数据格式异常，请稍后重试"
        "invalid_anchor" -> "主播信息无效或格式异常"
        "invalid_profile" -> "账号资料数据异常，请稍后重试"
        "invalid_transcript" -> "文稿数据格式异常，请稍后重试"
        "invalid_skip_recommendation" -> "推荐片头片尾数据异常"
        "repeated_page" -> "列表已到达末尾或分页数据重复，请刷新重试"
        "duplicate_page" -> "专辑目录分页出现重复数据，请刷新重试"
        "history_limit" -> "云端收听历史已达到最大加载页数"
        "history_unconfirmed" -> "云端收听进度上传结果待确认，请稍后重试"
        "comment_limit" -> "评论列表已达到最大加载页数"
        "response_too_large" -> "服务器返回数据过大"
        "invalid_json", "invalid_response" -> "喜马拉雅返回数据格式异常，请稍后重试"
        "rejected" -> "喜马拉雅接口拒绝了该请求"
        else -> "喜马拉雅操作失败（$code）"
    }

    private fun upstreamSuffix(base: String, upstreamCode: Int?): String =
        if (upstreamCode != null) "$base（错误码 $upstreamCode）" else base

    fun formatQuota(quota: Quota): String = formatQuotaSeconds(quota.remainingSeconds, quota.newDevice)

    fun formatQuotaSeconds(seconds: Long, newDevice: Boolean): String {
        if (newDevice && seconds <= 0L) return "新设备畅听"
        if (seconds <= 0L) return "0 分钟"
        val hours = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            Quota.isFreeDay(seconds) -> "${hours} 小时 ${mins} 分钟（今日畅听）"
            hours > 0L && mins > 0L -> "${hours} 小时 ${mins} 分钟"
            hours > 0L -> "${hours} 小时"
            mins > 0L -> "${mins} 分钟"
            else -> "${secs} 秒"
        }
    }
}
