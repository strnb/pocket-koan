package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoLibraryTest {

    @Test
    fun requiredPermissionsFollowThePlatformRules() {
        assertThat(PhotoLibrary.requiredPermissions(26))
            .containsExactly(READ_EXTERNAL_STORAGE)
            .inOrder()
        assertThat(PhotoLibrary.requiredPermissions(29))
            .containsExactly(READ_EXTERNAL_STORAGE)
            .inOrder()
        assertThat(PhotoLibrary.requiredPermissions(32))
            .containsExactly(READ_EXTERNAL_STORAGE)
            .inOrder()
        assertThat(PhotoLibrary.requiredPermissions(33))
            .containsExactly(READ_MEDIA_IMAGES)
            .inOrder()
        assertThat(PhotoLibrary.requiredPermissions(34))
            .containsExactly(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
            .inOrder()
        assertThat(PhotoLibrary.requiredPermissions(35))
            .containsExactly(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
            .inOrder()
    }

    @Test
    fun requiredPermissionsHaveNoDuplicates() {
        listOf(26, 29, 32, 33, 34, 35).forEach { sdk ->
            assertThat(PhotoLibrary.requiredPermissions(sdk)).containsNoDuplicates()
        }
    }

    @Test
    fun sdk33WithBothPermissionsIsNotPartial() {
        assertThat(
            PhotoLibrary.hasPartialAccess(
                33,
                setOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED),
            ),
        ).isFalse()
    }

    @Test
    fun sdk34WithOnlyVisualSelectionIsPartial() {
        assertThat(
            PhotoLibrary.hasPartialAccess(34, setOf(READ_MEDIA_VISUAL_USER_SELECTED)),
        ).isTrue()
    }

    @Test
    fun sdk34WithBothPermissionsIsFullAccess() {
        assertThat(
            PhotoLibrary.hasPartialAccess(
                34,
                setOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED),
            ),
        ).isFalse()
    }

    @Test
    fun sdk34WithNeitherPermissionIsDenied() {
        assertThat(PhotoLibrary.hasPartialAccess(34, emptySet())).isFalse()
    }

    private companion object {
        const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
        const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
        const val READ_MEDIA_VISUAL_USER_SELECTED =
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    }
}
