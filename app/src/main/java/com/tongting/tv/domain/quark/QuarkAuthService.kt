package com.tongting.tv.domain.quark

import com.google.gson.JsonParser
import com.tongting.tv.data.prefs.ParentalPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.UUID

/**
 * Handles Quark Cloud Drive authentication:
 * 1. Official QR code scan login via Quark Mobile App (uop.quark.cn -> su.quark.cn -> pan.quark.cn)
 * 2. Manual Cookie paste fallback (via phone LAN web admin page)
 * 3. Account nickname & VIP membership query
 */
class QuarkAuthService(
    private val httpClient: OkHttpClient,
    private val prefs: ParentalPrefs
) {
    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) quark-cloud-drive/2.5.20 Chrome/100.0.4896.160 Electron/18.3.5.4-b478491100 Safari/537.36 Channel/pckk_other_ch"
        const val REFERER = "https://pan.quark.cn/"
        private const val CLIENT_ID = "532"
    }

    suspend fun createQrLoginSession(): Result<QuarkQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val requestId = UUID.randomUUID().toString()
            val url = "https://uop.quark.cn/cas/ajax/getTokenForQrcodeLogin" +
                "?client_id=$CLIENT_ID&v=1.2&request_id=$requestId"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("获取扫码令牌失败（HTTP ${resp.code}）")
                val body = resp.body?.string().orEmpty()
                val root = JsonParser.parseString(body).asJsonObject
                val status = root.get("status")?.asInt ?: -1
                if (status != 2000000) {
                    val msg = root.get("message")?.asString ?: "状态码 $status"
                    error("夸克扫码接口返回异常：$msg")
                }
                val token = root.getAsJsonObject("data")
                    ?.getAsJsonObject("members")
                    ?.get("token")
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
                    ?: error("未能解析扫码 token")

                val encodedToken = URLEncoder.encode(token, "UTF-8")
                val qrUrl = "https://su.quark.cn/4_eMHBJ?token=$encodedToken" +
                    "&client_id=$CLIENT_ID&ssb=weblogin&uc_param_str=" +
                    "&uc_biz_str=S%3Acustom%7COPT%3ASAREA%400%7COPT%3AIMMERSIVE%401%7COPT%3ABACK_BTN_STYLE%400"

                QuarkQrSession(
                    token = token,
                    requestId = requestId,
                    qrContentUrl = qrUrl
                )
            }
        }
    }

    suspend fun pollQrStatus(session: QuarkQrSession): QuarkQrPollResult = withContext(Dispatchers.IO) {
        try {
            val encodedToken = URLEncoder.encode(session.token, "UTF-8")
            val url = "https://uop.quark.cn/cas/ajax/getServiceTicketByQrcodeToken" +
                "?client_id=$CLIENT_ID&v=1.2&token=$encodedToken&request_id=${session.requestId}"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext QuarkQrPollResult.Error("网络请求失败（HTTP ${resp.code}）")
                }
                val body = resp.body?.string().orEmpty()
                val root = JsonParser.parseString(body).asJsonObject
                when (val status = root.get("status")?.asInt ?: -1) {
                    2000000 -> {
                        val ticket = root.getAsJsonObject("data")
                            ?.getAsJsonObject("members")
                            ?.get("service_ticket")
                            ?.asString
                            .orEmpty()
                        if (ticket.isBlank()) {
                            QuarkQrPollResult.Error("已扫码但未拿到登录票据")
                        } else {
                            QuarkQrPollResult.Confirmed(ticket)
                        }
                    }
                    50004001 -> QuarkQrPollResult.Waiting
                    50004002 -> QuarkQrPollResult.Expired
                    else -> {
                        val msg = root.get("message")?.asString ?: "等待确认($status)"
                        if (msg.contains("过期") || msg.contains("失效")) {
                            QuarkQrPollResult.Expired
                        } else {
                            QuarkQrPollResult.Waiting
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            QuarkQrPollResult.Error(t.message ?: "轮询扫码状态失败")
        }
    }

    suspend fun completeLoginWithTicket(serviceTicket: String): Result<QuarkAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedSt = URLEncoder.encode(serviceTicket, "UTF-8")
            val accountUrl = "https://pan.quark.cn/account/info?st=$encodedSt&lw=scan"
            val req = Request.Builder()
                .url(accountUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .get()
                .build()

            var mergedCookie = ""
            var nickname = "夸克用户"

            httpClient.newCall(req).execute().use { resp ->
                mergedCookie = QuarkCookieMerger.mergeSetCookieHeaders(mergedCookie, resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                runCatching {
                    val root = JsonParser.parseString(body).asJsonObject
                    val data = root.getAsJsonObject("data")
                    data?.get("nickname")?.asString?.takeIf { it.isNotBlank() }?.let { nickname = it }
                }
            }

            // Warm up drive-pc domain to collect __puus cookie issued by clouddrive
            val configReq = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/config?pr=ucpro&fr=pc&uc_param_str=")
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .header("Cookie", mergedCookie)
                .get()
                .build()

            httpClient.newCall(configReq).execute().use { resp ->
                mergedCookie = QuarkCookieMerger.mergeSetCookieHeaders(mergedCookie, resp.headers("Set-Cookie"))
            }

            if (mergedCookie.isBlank()) {
                error("未能换取有效登录凭证，请重试或改用手机端粘贴 Cookie 登录")
            }

            val memberInfo = fetchMemberInfo(mergedCookie, fallbackNickname = nickname)
            prefs.saveQuarkSession(
                cookie = memberInfo.second,
                nickname = memberInfo.first.nickname,
                memberLabel = memberInfo.first.memberLabel
            )
            memberInfo.first
        }
    }

    suspend fun loginWithCookie(rawCookie: String): Result<QuarkAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = QuarkCookieMerger.sanitize(rawCookie)
            if (!QuarkCookieMerger.hasEssentialSessionToken(clean)) {
                error("Cookie 格式不完整，请从 pan.quark.cn 复制包含 __pus / __puus 的完整 Cookie")
            }

            // Validate cookie against account/info and clouddrive/member
            var mergedCookie = clean
            var nickname = "夸克用户"
            val accReq = Request.Builder()
                .url("https://pan.quark.cn/account/info?fr=pc&platform=pc")
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .header("Cookie", mergedCookie)
                .get()
                .build()

            httpClient.newCall(accReq).execute().use { resp ->
                mergedCookie = QuarkCookieMerger.mergeSetCookieHeaders(mergedCookie, resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                runCatching {
                    val data = JsonParser.parseString(body).asJsonObject.getAsJsonObject("data")
                    data?.get("nickname")?.asString?.takeIf { it.isNotBlank() }?.let { nickname = it }
                }
            }

            // Verify actual clouddrive API access
            val testReq = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/file/sort?pr=ucpro&fr=pc&pdir_fid=0&_page=1&_size=1&_fetch_total=1")
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .header("Cookie", mergedCookie)
                .get()
                .build()

            httpClient.newCall(testReq).execute().use { resp ->
                mergedCookie = QuarkCookieMerger.mergeSetCookieHeaders(mergedCookie, resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                val status = root?.get("status")?.asInt ?: resp.code
                if (resp.code == 401 || status == 401 || status == 403 || root?.get("data") == null) {
                    error("Cookie 已失效或无网盘访问权限，请重新复制最新 Cookie")
                }
            }

            val memberInfo = fetchMemberInfo(mergedCookie, fallbackNickname = nickname)
            prefs.saveQuarkSession(
                cookie = memberInfo.second,
                nickname = memberInfo.first.nickname,
                memberLabel = memberInfo.first.memberLabel
            )
            memberInfo.first
        }
    }

    suspend fun logout() {
        prefs.clearQuarkSession()
    }

    private fun fetchMemberInfo(cookie: String, fallbackNickname: String): Pair<QuarkAccountInfo, String> {
        var latestCookie = cookie
        var isVip = false
        var memberLabel = "普通用户"
        var totalCap = 0L
        var usedCap = 0L
        var nickname = fallbackNickname

        runCatching {
            val req = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/member?pr=ucpro&fr=pc&uc_param_str=&fetch_subscribe=true&_ch=home")
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .header("Cookie", latestCookie)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                latestCookie = QuarkCookieMerger.mergeSetCookieHeaders(latestCookie, resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                val data = JsonParser.parseString(body).asJsonObject.getAsJsonObject("data")
                if (data != null) {
                    val memberType = data.get("member_type")?.asString.orEmpty().uppercase()
                    totalCap = data.get("total_capacity")?.asLong ?: 0L
                    usedCap = data.get("use_capacity")?.asLong ?: 0L
                    data.get("nickname")?.asString?.takeIf { it.isNotBlank() }?.let { nickname = it }
                    when {
                        memberType.contains("SUPER") || memberType.contains("SVIP") -> {
                            isVip = true
                            memberLabel = "夸克 SVIP 会员"
                        }
                        memberType.contains("VIP") && !memberType.contains("NORMAL") -> {
                            isVip = true
                            memberLabel = "夸克 VIP 会员"
                        }
                        else -> {
                            isVip = false
                            memberLabel = "夸克普通用户"
                        }
                    }
                }
            }
        }

        return QuarkAccountInfo(
            nickname = nickname,
            isVip = isVip,
            memberLabel = memberLabel,
            totalCapacityBytes = totalCap,
            usedCapacityBytes = usedCap
        ) to latestCookie
    }
}
