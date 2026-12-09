#ifndef MP3ENC_H
#define MP3ENC_H

void *mp3enc_open(int sample_rate, int channels, int bitrate_kbps);
int mp3enc_encode(void *h, const short *pcm, int frames, int channels,
                  unsigned char *out, int out_size);
int mp3enc_flush(void *h, unsigned char *out, int out_size);
void mp3enc_close(void *h);

#endif
