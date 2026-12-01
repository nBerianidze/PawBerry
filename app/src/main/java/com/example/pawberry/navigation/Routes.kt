package com.example.pawberry.navigation

import com.example.pawberry.R

object Routes {
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val HOME = "home"
    const val MY_PETS = "my_pets"
    const val ADD_PET = "add_pet"
    const val REMINDERS = "reminders"
    const val REMINDER_ID_ARG = "reminderId"

    const val PET_ID_ARG = "petId"
    const val CATEGORY_ARG = "category"

    /** Pet detail, e.g. `pet_profile/64f...`. */
    const val PET_PROFILE = "pet_profile/{$PET_ID_ARG}"
    fun petProfile(petId: String) = "pet_profile/$petId"

    /** Edit form for an existing pet. */
    const val EDIT_PET = "edit_pet/{$PET_ID_ARG}"
    fun editPet(petId: String) = "edit_pet/$petId"

    /**
     * Treatment history for one category of one pet.
     * The category travels as the enum name so it is always URL safe.
     */
    const val PET_CATEGORY = "pet_category/{$PET_ID_ARG}/{$CATEGORY_ARG}"
    fun petCategory(petId: String, category: String) = "pet_category/$petId/$category"

    /**
     * New reminder form. Both arguments are optional: opening it from a pet's category
     * screen pre-selects that pet and category, opening it from Reminders does not.
     */
    const val ADD_REMINDER = "add_reminder?$PET_ID_ARG={$PET_ID_ARG}&$CATEGORY_ARG={$CATEGORY_ARG}"
    const val EDIT_REMINDER = "edit_reminder/{$REMINDER_ID_ARG}"
    fun editReminder(reminderId: String) = "edit_reminder/$reminderId"

    fun addReminder(petId: String? = null, category: String? = null): String =
        if (petId == null || category == null) {
            "add_reminder"
        } else {
            "add_reminder?$PET_ID_ARG=$petId&$CATEGORY_ARG=$category"
        }
}

enum class BottomNavItem(
    val route: String,
    val label: String,
    val icon: Int,
    /** False for artwork that already carries its own colours and must not be tinted. */
    val tintIcon: Boolean = true,
) {
    HOME(Routes.HOME, "Home", R.drawable.home_icon, tintIcon = false),
    MY_PETS(Routes.MY_PETS, "My Pets", R.drawable.ic_pets),
    REMINDERS(Routes.REMINDERS, "Reminders", R.drawable.ic_reminders),
}
