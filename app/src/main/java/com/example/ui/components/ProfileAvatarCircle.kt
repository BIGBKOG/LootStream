package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ContentRatingLimit
import com.example.data.model.HostProfile
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen

/**
 * Circular profile avatar button displayed on the Home page top-left header.
 * Shows the active host-synced profile initial + color ring and compact rating limit badge.
 */
@Composable
fun ProfileAvatarCircle(
    profile: HostProfile?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    onClick: () -> Unit
) {
    val accentColor = remember(profile?.avatarColorHex) {
        if (profile == null) {
            NeonCyan
        } else {
            runCatching { Color(android.graphics.Color.parseColor(profile.avatarColorHex)) }
                .getOrElse { NeonCyan }
        }
    }

    Box(
        modifier = modifier
            .size(maxOf(48.dp, size))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = false, radius = (size / 2) + 6.dp),
                role = Role.Button,
                onClickLabel = if (profile != null) {
                    "Switch Profile (${profile.name}, ${profile.maxRating.label})"
                } else {
                    "Manage Host Profiles"
                },
                onClick = onClick
            )
            .testTag("home_profile_avatar_circle"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    brush = Brush.sweepGradient(
                        listOf(
                            accentColor,
                            NeonGreen,
                            accentColor
                        )
                    ),
                    shape = CircleShape
                )
                .background(Color(0xFF10141E)),
            contentAlignment = Alignment.Center
        ) {
            if (profile != null && profile.name.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF1E293B),
                                    Color(0xFF0F172A)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = profile.initial,
                        fontSize = (size.value * 0.44f).sp,
                        fontWeight = FontWeight.Black,
                        color = accentColor
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF172033),
                                    Color(0xFF0B0F19)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Host Profiles",
                        tint = NeonCyan,
                        modifier = Modifier.size(size * 0.55f)
                    )
                }
            }
        }

        if (profile != null && profile.maxRating != ContentRatingLimit.NC_17) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = Color(0xEE064E3B),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
            ) {
                Text(
                    text = profile.maxRating.label,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeonGreen,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                )
            }
        }
    }
}
