package com.gathin.homefieldtv;

import android.content.Context;
import android.opengl.GLES20;

import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

import com.gathin.homefieldtv.prefs.Enhance;

import java.util.ArrayList;
import java.util.List;

/**
 * Enhance picture's passes as Media3 video effects: the edge-adaptive upscale to the plan's size, then the contrast-adaptive
 * sharpen (Enhance holds the shaders and the plan). Each pass is one draw of one quad, its maths half precision, on
 * 8-bit textures; a plan of one pass is the sharpen alone at the picture's own size.
 */
@OptIn(markerClass = UnstableApi.class)
final class EnhanceGl {
    private EnhanceGl() {}

    /** The effects for a plan that is on, in the order they run. */
    static List<Effect> effects(Enhance.Plan plan) {
        List<Effect> out = new ArrayList<>();
        if (plan.passes == 2) out.add(new Pass(true, plan.outW, plan.outH, 0f));
        out.add(new Pass(false, plan.outW, plan.outH, plan.sharp));
        return out;
    }

    private static final class Pass implements GlEffect {
        final boolean upscale;
        final int outW, outH;
        final float sharp;

        Pass(boolean upscale, int outW, int outH, float sharp) {
            this.upscale = upscale;
            this.outW = outW;
            this.outH = outH;
            this.sharp = sharp;
        }

        @Override public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr) throws VideoFrameProcessingException {
            return new Program(this);
        }

        @Override public boolean isNoOp(int inputWidth, int inputHeight) {
            return false;
        }
    }

    private static final class Program extends BaseGlShaderProgram {
        private final Pass pass;
        private final GlProgram gl;
        private int inW, inH;

        Program(Pass pass) throws VideoFrameProcessingException {
            // 8-bit textures between the passes (HDR never gets here), one texture in flight.
            super(/* useHighPrecisionColorComponents= */ false, /* texturePoolCapacity= */ 1);
            this.pass = pass;
            try {
                gl = new GlProgram(Enhance.VERTEX, pass.upscale ? Enhance.EASU : Enhance.RCAS);
                gl.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
                gl.setFloatsUniform("uTransformationMatrix", GlUtil.create4x4IdentityMatrix());
                gl.setFloatsUniform("uTexTransformationMatrix", GlUtil.create4x4IdentityMatrix());
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        @Override public Size configure(int inputWidth, int inputHeight) {
            inW = inputWidth;
            inH = inputHeight;
            if (!pass.upscale) return new Size(inputWidth, inputHeight);
            // The plan's width, whatever the picture's height has become (a stream stepping to another size).
            int h = Math.max(2, Math.round(pass.outW * (inputHeight / (float) inputWidth) / 2f) * 2);
            return new Size(pass.outW, h);
        }

        @Override public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
            try {
                gl.use();
                gl.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
                if (pass.upscale) {
                    gl.setFloatsUniform("uSrcSize", new float[]{inW, inH});
                } else {
                    gl.setFloatsUniform("uTexel", new float[]{1f / inW, 1f / inH});
                    gl.setFloatUniform("uSharp", pass.sharp);
                }
                gl.bindAttributesAndUniforms();
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                GlUtil.checkGlError();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e, presentationTimeUs);
            }
        }

        @Override public void release() throws VideoFrameProcessingException {
            super.release();
            try {
                gl.delete();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
