package com.datingapp.backend.media;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Phase 7: what counts as one of our stored uploads, and the V7 rewrite of staff URLs. */
class MediaUrlsTest {

    private static final String NAME = "3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.jpg";

    @Test
    void onlyLowerCaseUuidJpgOrPngNamesAreStoredNames(){
        assertThat(MediaUrls.isStoredFileName(NAME)).isTrue();
        assertThat(MediaUrls.isStoredFileName("3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.png")).isTrue();

        assertThat(MediaUrls.isStoredFileName("3F2B8C1E-9D4A-4B6E-8F10-2A3B4C5D6E7F.jpg")).isFalse();
        assertThat(MediaUrls.isStoredFileName("3f2b8c1e-9d4a-4b6e-8f10-2a3b4c5d6e7f.gif")).isFalse();
        assertThat(MediaUrls.isStoredFileName("../application.properties")).isFalse();
        assertThat(MediaUrls.isStoredFileName("..%2F" + NAME)).isFalse();
        assertThat(MediaUrls.isStoredFileName(NAME + "/x")).isFalse();
        assertThat(MediaUrls.isStoredFileName("")).isFalse();
        assertThat(MediaUrls.isStoredFileName(null)).isFalse();
    }

    @Test
    void relativeUploadUrlsAreRecognised(){
        assertThat(MediaUrls.isStoredUpload("/uploads/" + NAME)).isTrue();
        assertThat(MediaUrls.isStoredUpload("http://localhost:8080/uploads/" + NAME)).isFalse();
        assertThat(MediaUrls.isStoredUpload("/uploads/../uploads/" + NAME)).isFalse();
    }

    @Test
    void theOldAbsoluteStaffUrlsBecomeRelativeAndNothingElseIsGuessed(){
        assertThat(MediaUrls.toRelative("http://localhost:8080/uploads/" + NAME)).contains("/uploads/" + NAME);
        assertThat(MediaUrls.toRelative("https://api.soulm.example/uploads/" + NAME)).contains("/uploads/" + NAME);
        assertThat(MediaUrls.toRelative("/uploads/" + NAME)).contains("/uploads/" + NAME);

        assertThat(MediaUrls.toRelative("https://evil.example/tracker.gif")).isEmpty();
        assertThat(MediaUrls.toRelative("https://evil.example/uploads/" + NAME + "?x=1")).isEmpty();
        assertThat(MediaUrls.toRelative("javascript:alert(1)")).isEmpty();
        assertThat(MediaUrls.toRelative("http://localhost:8080/static/" + NAME)).isEmpty();
        assertThat(MediaUrls.toRelative(null)).isEmpty();
    }
}
