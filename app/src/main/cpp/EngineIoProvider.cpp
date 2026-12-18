#include "engine_api.h"

#include <cstring>
#include <mutex>

namespace {
std::mutex gProviderMutex;
SpIoProvider gProvider{};
bool gProviderInstalled = false;

SpIoProvider snapshotProvider(bool* installed) {
    std::lock_guard<std::mutex> lock(gProviderMutex);
    *installed = gProviderInstalled;
    return gProvider;
}
}

void siliconplayer_set_io_provider(const SpIoProvider* provider) {
    std::lock_guard<std::mutex> lock(gProviderMutex);
    if (provider == nullptr) {
        gProvider = SpIoProvider{};
        gProviderInstalled = false;
        return;
    }
    gProvider = *provider;
    gProviderInstalled = true;
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_open_smb_avio_handle(const char* requestUri, int64_t* outHandleId) {
    if (requestUri == nullptr || outHandleId == nullptr) return 0;
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.open_smb_avio == nullptr) return 0;
    return provider.open_smb_avio(provider.user_data, requestUri, outHandleId) != 0 ? 1 : 0;
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_read_smb_avio_handle(int64_t handleId, int64_t offset, uint8_t* buffer, int length) {
    if (buffer == nullptr || length <= 0) return -1;
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.read_smb_avio == nullptr) return -1;
    return provider.read_smb_avio(provider.user_data, handleId, offset, buffer, length);
}

extern "C" __attribute__((visibility("default")))
int64_t siliconplayer_get_smb_avio_handle_size(int64_t handleId) {
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.get_smb_avio_size == nullptr) return -1;
    return provider.get_smb_avio_size(provider.user_data, handleId);
}

extern "C" __attribute__((visibility("default")))
void siliconplayer_close_smb_avio_handle(int64_t handleId) {
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.close_smb_avio == nullptr) return;
    provider.close_smb_avio(provider.user_data, handleId);
}

extern "C" __attribute__((visibility("default")))
void siliconplayer_cancel_smb_avio_handles(void) {
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.cancel_smb_avio == nullptr) return;
    provider.cancel_smb_avio(provider.user_data);
}

extern "C" __attribute__((visibility("default")))
int siliconplayer_resolve_archive_companion_path(
        const char* basePath,
        const char* requestedPath,
        char* outputPath,
        size_t outputPathSize
) {
    if (basePath == nullptr || requestedPath == nullptr || outputPath == nullptr || outputPathSize == 0) {
        return 0;
    }
    outputPath[0] = '\0';
    bool installed = false;
    SpIoProvider provider = snapshotProvider(&installed);
    if (!installed || provider.resolve_archive_companion == nullptr) return 0;
    return provider.resolve_archive_companion(
            provider.user_data,
            basePath,
            requestedPath,
            outputPath,
            outputPathSize
    );
}
