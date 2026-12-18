// 작은 삼각형 래스터라이저 (깊이 버퍼 + 정점 속성 보간). 셰이딩은 파이썬(numpy)에서 한다.
// 사용: raster in.bin out.bin W H
// in : int32 N, int32 A, 그리고 N개 [int32 재질, float 정점3개 x A] (A 중 앞 3개 = 화면x, 화면y, 깊이(작을수록 가까움))
// out: float depth[W*H], int32 mat[W*H](-1=빈칸), float attr[W*H*(A-3)]
#include <stdio.h>
#include <stdlib.h>
#include <math.h>
#include <float.h>

int main(int argc, char **argv) {
    if (argc < 5) { fprintf(stderr, "usage\n"); return 1; }
    int W = atoi(argv[3]), H = atoi(argv[4]);
    FILE *f = fopen(argv[1], "rb");
    int N, A; fread(&N, 4, 1, f); fread(&A, 4, 1, f);
    int K = A - 3;
    float *depth = malloc(sizeof(float) * W * H);
    int *mat = malloc(sizeof(int) * W * H);
    float *attr = calloc((size_t)W * H * K, sizeof(float));
    for (int i = 0; i < W * H; i++) { depth[i] = FLT_MAX; mat[i] = -1; }
    float *v = malloc(sizeof(float) * 3 * A);
    for (int t = 0; t < N; t++) {
        int m; fread(&m, 4, 1, f); fread(v, sizeof(float), 3 * A, f);
        float *p0 = v, *p1 = v + A, *p2 = v + 2 * A;
        float area = (p1[0] - p0[0]) * (p2[1] - p0[1]) - (p2[0] - p0[0]) * (p1[1] - p0[1]);
        if (fabsf(area) < 1e-9f) continue;
        int x0 = (int)floorf(fminf(p0[0], fminf(p1[0], p2[0]))), x1 = (int)ceilf(fmaxf(p0[0], fmaxf(p1[0], p2[0])));
        int y0 = (int)floorf(fminf(p0[1], fminf(p1[1], p2[1]))), y1 = (int)ceilf(fmaxf(p0[1], fmaxf(p1[1], p2[1])));
        if (x0 < 0) x0 = 0; if (y0 < 0) y0 = 0; if (x1 >= W) x1 = W - 1; if (y1 >= H) y1 = H - 1;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            float px = x + 0.5f, py = y + 0.5f;
            float w0 = ((p1[0] - px) * (p2[1] - py) - (p2[0] - px) * (p1[1] - py)) / area;
            float w1 = ((p2[0] - px) * (p0[1] - py) - (p0[0] - px) * (p2[1] - py)) / area;
            float w2 = 1.f - w0 - w1;
            if (w0 < -1e-5f || w1 < -1e-5f || w2 < -1e-5f) continue;
            float z = w0 * p0[2] + w1 * p1[2] + w2 * p2[2];
            int idx = y * W + x;
            if (z >= depth[idx]) continue;
            depth[idx] = z; mat[idx] = m;
            float *o = attr + (size_t)idx * K;
            for (int k = 0; k < K; k++) o[k] = w0 * p0[3 + k] + w1 * p1[3 + k] + w2 * p2[3 + k];
        }
    }
    fclose(f);
    FILE *g = fopen(argv[2], "wb");
    fwrite(depth, sizeof(float), W * H, g); fwrite(mat, sizeof(int), W * H, g);
    fwrite(attr, sizeof(float), (size_t)W * H * K, g); fclose(g);
    return 0;
}
