#pragma once

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct SpIoProvider {
    void* user_data;

    int (*resolve_archive_companion)(
            void* user_data,
            const char* base_path,
            const char* requested_path,
            char* output_path,
            size_t output_path_size
    );

    int (*open_smb_avio)(void* user_data, const char* request_uri, int64_t* out_handle_id);
    int (*read_smb_avio)(void* user_data, int64_t handle_id, int64_t offset, uint8_t* buffer, int length);
    int64_t (*get_smb_avio_size)(void* user_data, int64_t handle_id);
    void (*close_smb_avio)(void* user_data, int64_t handle_id);
    void (*cancel_smb_avio)(void* user_data);
} SpIoProvider;

// NULL clears the provider installed by the host.
__attribute__((visibility("default")))
void siliconplayer_set_io_provider(const SpIoProvider* provider);

int siliconplayer_open_smb_avio_handle(const char* request_uri, int64_t* out_handle_id);
int siliconplayer_read_smb_avio_handle(int64_t handle_id, int64_t offset, uint8_t* buffer, int length);
int64_t siliconplayer_get_smb_avio_handle_size(int64_t handle_id);
void siliconplayer_close_smb_avio_handle(int64_t handle_id);
void siliconplayer_cancel_smb_avio_handles(void);

int siliconplayer_resolve_archive_companion_path(
        const char* base_path,
        const char* requested_path,
        char* output_path,
        size_t output_path_size
);

int siliconplayer_get_uade_runtime_paths(
        char* base_dir,
        size_t base_dir_size,
        char* uade_core_path,
        size_t uade_core_path_size
);

#ifdef __cplusplus
}
#endif
