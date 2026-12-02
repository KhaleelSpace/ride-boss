package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DriverProfileRegistrationFlowTest {

    @Test
    fun registrationRequiresManualVehicleSelection_andPlacesSaveAfterVehicleCategory() {
        val screen = source("ui/screens/account/AccountScreen.kt")
        val vehicle = screen.indexOf("// Driver Configuration: Vehicle Type")
        val save = screen.indexOf("// Save Profile Button")
        val platforms = screen.indexOf("// Driver Configuration: Preferred Platforms")

        assertTrue(vehicle >= 0)
        assertTrue(save > vehicle)
        assertTrue(platforms > save)
        assertTrue(screen.contains("mutableStateOf(if (isProfileIncomplete) null else user?.vehicleType)"))
        assertTrue(screen.contains("Mobile Number *"))
        assertTrue(screen.contains("Operating State *"))
        assertTrue(screen.contains("trimmedMobile.isBlank()"))
        assertTrue(screen.contains("trimmedState.isBlank()"))
        assertTrue(screen.contains("Please select your vehicle category"))
        assertTrue(screen.contains("enabled = !isSavingProfile && !isNavigatingHome"))
        assertTrue(screen.contains("profileSaveError = null"))
        assertTrue(screen.contains("profileSaveError = message"))
        assertTrue(screen.contains("\"Saving...\""))
        assertTrue(screen.contains("testTag(\"profile_save_error\")"))
        assertFalse(screen.contains("user?.vehicleType ?: VehicleType.AUTO_RICKSHAW"))
    }

    @Test
    fun registrationWaitsForBackendConfirmation_andShowsSuccessBeforeHomeNavigation() {
        val screen = source("ui/screens/account/AccountScreen.kt")
        val navigation = source("ui/navigation/RideBossNavGraph.kt")
        val viewModel = source("viewmodel/RideBossViewModel.kt")
        val repository = source("repository/AuthRepository.kt")

        assertTrue(screen.contains("Profile details saved successfully"))
        assertTrue(screen.contains("delay(2200)"))
        assertTrue(screen.contains("onProfileSaved()"))
        assertTrue(navigation.contains("requireRemoteSave = user?.requiresDriverProfileCompletion() == true"))
        assertTrue(viewModel.contains("onComplete?.invoke(result)"))
        assertTrue(viewModel.contains("withTimeout(20_000L)"))
        assertTrue(viewModel.contains("throw cancelled"))

        val strictSave = repository.indexOf("if (requireRemoteSave)")
        val localFallback = repository.indexOf("// Existing profile-edit flows retain their previous local fallback behavior.")
        assertTrue(strictSave >= 0)
        assertTrue(localFallback > strictSave)
        assertTrue(repository.contains("The server could not save your profile. Please try again."))
    }

    private fun source(relative: String): String {
        val file = File("app/src/main/java/com/example/$relative")
            .takeIf { it.exists() }
            ?: File("src/main/java/com/example/$relative")
        assertTrue("Missing source file: ${file.path}", file.exists())
        return file.readText()
    }
}
