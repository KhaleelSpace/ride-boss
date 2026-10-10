package com.example.ui.screens.update

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.network.NetworkClient
import com.example.repository.UpdateEligibility

@Composable
fun UpdateRequiredScreen(state: UpdateEligibility, onRetry: () -> Unit) {
    val context = LocalContext.current
    val origin = NetworkClient.getBaseUrl().substringBefore("/api/v1/").trimEnd('/')
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (state == UpdateEligibility.MANDATORY) "Ride Boss Update Required" else "Ride Boss Verification Needed",
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (state == UpdateEligibility.MANDATORY)
                "Please install the latest Ride Boss version to continue."
            else "Connect to the internet and retry version verification to continue.",
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$origin/download")))
            }
        ) { Text("DOWNLOAD LATEST VERSION") }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onRetry) { Text("RETRY") }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/RideBossSupport")))
            }
        ) { Text("CONTACT SUPPORT") }
    }
}
