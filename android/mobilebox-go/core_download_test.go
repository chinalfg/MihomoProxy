package mobilebox

import (
	"net/http"
	"testing"
)

func TestPickCoreAsset(t *testing.T) {
	assets := []coreReleaseAsset{
		{Name: "dance-rs-0.5.30-arm64.gz.sha256", BrowserDownloadURL: "https://example.com/a.sha256"},
		{Name: "mihomo-android-arm64.apk", BrowserDownloadURL: "https://example.com/a.apk"},
		{Name: "dance-rs-linux-amd64.gz", BrowserDownloadURL: "https://example.com/amd64.gz"},
		{Name: "other-arm64.zip", BrowserDownloadURL: "https://example.com/other.zip"},
		{Name: "dance-rs-0.5.30-arm64.gz", BrowserDownloadURL: "https://example.com/dance.gz"},
	}
	got, ok := pickCoreAsset(assets)
	if !ok || got.Name != "dance-rs-0.5.30-arm64.gz" {
		t.Fatalf("pick = %+v ok=%v", got, ok)
	}
	if _, ok := pickCoreAsset(nil); ok {
		t.Fatal("empty assets should not pick")
	}
	if _, ok := pickCoreAsset([]coreReleaseAsset{{Name: "dance-rs-arm64.gz"}}); ok {
		t.Fatal("asset without URL should not pick")
	}
}

func TestDirectClientNoProxy(t *testing.T) {
	tr, ok := directHTTPClient().Transport.(*http.Transport)
	if !ok {
		t.Fatal("transport type")
	}
	if tr.Proxy != nil {
		t.Fatal("direct client must not use a proxy")
	}
}
