#include <stdlib.h>
#include "lame.h"
#include "mp3enc.h"

void *mp3enc_open(int sample_rate, int channels, int bitrate_kbps) {
    lame_global_flags *gfp = lame_init();
    if (!gfp) return NULL;
    lame_set_in_samplerate(gfp, sample_rate);
    lame_set_num_channels(gfp, channels);
    /* MP3 tops out at 48 kHz; let LAME resample anything higher. */
    if (sample_rate > 48000) lame_set_out_samplerate(gfp, 48000);
    lame_set_mode(gfp, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_brate(gfp, bitrate_kbps);
    lame_set_VBR(gfp, vbr_off);
    lame_set_quality(gfp, 2);
    lame_set_bWriteVbrTag(gfp, 0);
    if (lame_init_params(gfp) < 0) {
        lame_close(gfp);
        return NULL;
    }
    return gfp;
}

int mp3enc_encode(void *h, const short *pcm, int frames, int channels,
                  unsigned char *out, int out_size) {
    lame_global_flags *gfp = (lame_global_flags *) h;
    if (channels == 1)
        return lame_encode_buffer(gfp, pcm, pcm, frames, out, out_size);
    return lame_encode_buffer_interleaved(gfp, (short *) pcm, frames, out, out_size);
}

int mp3enc_flush(void *h, unsigned char *out, int out_size) {
    return lame_encode_flush((lame_global_flags *) h, out, out_size);
}

void mp3enc_close(void *h) {
    if (h) lame_close((lame_global_flags *) h);
}
