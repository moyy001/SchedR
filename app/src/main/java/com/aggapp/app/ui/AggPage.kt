package com.aggapp.app.ui

import com.schedule.rachelding.ui.theme.LifeHeading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.emilEnter
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText

/** 底部液态玻璃栏占位：三页内容都要让出这么高，否则最后一张卡会被挡住。 */
val AggBottomInset = 120.dp

/**
 * 快递模块三页共用的骨架。
 *
 * ★ 顶部只加一次状态栏内边距。之前每页都是「Scaffold 的 pad + 自己 statusBarsPadding」，
 *   两者叠加，标题被顶到屏幕四分之一处；这里统一收敛到 [statusBarsPadding] 一处。
 *
 * ★ 头部格式统一：大标题 26sp 粗体 + 13sp 副标题 + 右侧操作位，
 *   颜色走 CDS 文字令牌，明暗自动翻转。
 *
 * ★ 入场动效用 SchedR-Pro 的 EmilMotion（0.96 → 1 缩放 + 淡入 + 上浮），
 *   和主 App 其它页面同一套手感。
 */
@Composable
fun AggPage(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val enter = rememberEmilEnter(0, title)
    Column(
        Modifier
            .fillMaxSize()
            .background(CdsSurface.s0)
            .statusBarsPadding(),
    ) {
        LifeHeading(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 13.dp)
                .emilEnter(enter, riseDp = 6f),
        ) { action?.invoke() }
        content(PaddingValues(bottom = AggBottomInset))
    }
}
