/* Check (GumboCCodecTest.threads): the float reader's C locale is made once, thread-safely. Eight
 * threads, released together, each decode floats from their first one on, with separate codecs and
 * buffers; built with -fsanitize=thread, so a race on the locale's first use fails the run. With
 * -DINIT_FIRST, hamr_codec_init() runs before the threads (the no-allocation contract). */
#include <pthread.h>
#include <stdio.h>
#include <string.h>

#include "hamr_codec_sergen_json.h"

static const hamr_desc D_F32 = {0u, HAMR_K_F32, "F32", 4u, 0u, NULL, 0u, NULL, 0u, 0u, NULL, 0u, 0u, NULL, NULL, HAMR_ROLE_NONE};
static const char *const tags[] = {NULL};
static const hamr_sergen_json_annotations ann = {1u, tags, NULL};

enum { N = 8 };
static int failures = 0;
static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;

/* a barrier (macOS has no pthread_barrier_t): every thread waits until all N have arrived */
static pthread_cond_t all_here = PTHREAD_COND_INITIALIZER;
static int arrived = 0;
static void barrier(void) {
  pthread_mutex_lock(&lock);
  arrived++;
  if (arrived == N) {
    pthread_cond_broadcast(&all_here);
  } else {
    while (arrived < N) pthread_cond_wait(&all_here, &lock);
  }
  pthread_mutex_unlock(&lock);
}

static void *work(void *arg) {
  (void) arg;
  hamr_codec c = hamr_sergen_json_codec(&ann, NULL);
  static const char *const tokens[] = {"1.5", "0.100000001", "-2.5e-3", "3.40282347e+38", "1e-45"};
  static const float want[] = {1.5f, 0.1f, -2.5e-3f, 3.40282347e+38f, 1e-45f};
  barrier();
  for (int round = 0; round < 50; round++) {
    for (int i = 0; i < 5; i++) {
      float x = 0;
      hamr_codec_status s = hamr_codec_decode(&c, &D_F32, (const uint8_t *) tokens[i], strlen(tokens[i]), false, NULL, &x, NULL);
      if (s != HAMR_CODEC_OK || memcmp(&x, &want[i], 4) != 0) {
        pthread_mutex_lock(&lock);
        failures++;
        pthread_mutex_unlock(&lock);
      }
    }
  }
  return NULL;
}

int main(void) {
#ifdef INIT_FIRST
  hamr_codec_init();
#endif
  pthread_t ts[N];
  for (int i = 0; i < N; i++) pthread_create(&ts[i], NULL, work, NULL);
  for (int i = 0; i < N; i++) pthread_join(ts[i], NULL);
  printf("threads: %d threads decoded floats from a cold start; %d failures\n", N, failures);
  return failures == 0 ? 0 : 1;
}
