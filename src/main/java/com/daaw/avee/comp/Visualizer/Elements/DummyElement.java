package com.daaw.avee.comp.Visualizer.Elements;

import android.content.res.Resources;
import android.graphics.RectF;
import android.opengl.GLES20;

import java.util.HashMap;
import java.util.Map;

import com.daaw.avee.Common.UtilsFileSys;
import com.daaw.avee.PlayerCore;
import com.daaw.avee.R;
import com.daaw.avee.Common.Action3;
import com.daaw.avee.Common.Utils;
import com.daaw.avee.Common.Vec2f;
import com.daaw.avee.Common.tlog;
import com.daaw.avee.comp.Visualizer.CustomPropertiesList;
import com.daaw.avee.comp.Visualizer.Elements.Base.Element;
import com.daaw.avee.comp.Visualizer.Elements.Base.ElementImageLoader;
import com.daaw.avee.comp.Visualizer.Elements.Base.MVariableFloat;
import com.daaw.avee.comp.Visualizer.Graphic.IAtlasTexture;
import com.daaw.avee.comp.Visualizer.Graphic.IRenderState;
import com.daaw.avee.comp.Visualizer.Graphic.RenderPassData;
import com.daaw.avee.comp.Visualizer.Graphic.RenderState;
import com.daaw.avee.comp.Visualizer.Graphic.VMatrix;
import com.daaw.avee.comp.Visualizer.Graphic.VShaderBinder;
import com.daaw.avee.comp.Visualizer.Graphic.VShaderProgram;
import com.daaw.avee.comp.Visualizer.ICompositionDependencies;
import com.daaw.avee.comp.Visualizer.IDependencyResourceCounter;
import com.daaw.avee.comp.Visualizer.Meter;
import com.google.android.exoplayer2.text.ttml.TtmlNode;
import com.google.android.exoplayer2.util.MimeTypes;

import mdesl.graphics.glutils.FrameBuffer;
/* loaded from: classes.dex */
public class DummyElement extends Element {
    public static final String[] internalImages = {"composition:0"};
    public static final String typeName = "DummyElement";
    private VShaderProgram loadedShader;
    protected boolean reloadShader;
    public String shaderFrag;
    public String shaderVert;
    private Action3<RenderState, VShaderProgram, RenderPassData> shaderOnBindAction;
    ElementImageLoader targetImageLoader;

    public Map<String, MVariableFloat> u_values = new HashMap<>();
    public Map<String, float[]> valueProperties = new HashMap<>();

    public final VMatrix vpMatTmp;

    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public String getElementTypeName() {
        return typeName;
    }

    public void initCustomShader() {
        Resources resources = PlayerCore.s().getAppContext().getResources();
        this.shaderVert = UtilsFileSys.readResource(resources, R.raw.buffer_fisheye_vert);
        this.shaderFrag = UtilsFileSys.readResource(resources, R.raw.buffer_fisheye_frag);
    }

    public void initCustomValues() {
        addValueWithProperties("value1", 0.0f, -1.0f, 1.0f);
        addValueWithProperties("value2", 0.0f, -1.0f, 1.0f);
        // Cubiq/avee-re templates use up to u_value6 in custom shaders;
        // unregistered values stayed 0 (e.g. scale u_value4=0 -> black).
        addValueWithProperties("value3", 0.0f, -1.0f, 1.0f);
        addValueWithProperties("value4", 0.0f, -1.0f, 1.0f);
        addValueWithProperties("value5", 0.0f, -1.0f, 1.0f);
        addValueWithProperties("value6", 0.0f, -1.0f, 1.0f);
    }

    public void addValueWithProperties(String propertyName, float defaultValue, float minValue, float maxValue) {
        MVariableFloat variableFloat = MVariableFloat.CreateConstantFloat(defaultValue);

        u_values.put(propertyName, variableFloat);

        float[] properties = {defaultValue, minValue, maxValue};
        valueProperties.put(propertyName, properties);
    }

    public boolean isShaderEditable() {
        return true;
    }

    /** Subclasses with named uniforms (FOV, Liquify) bind them here. */
    protected void bindExtraUniforms(RenderState renderState, VShaderProgram program) {
    }

    /** GL wrap mode for the target texture. Default mirrored repeat,
     *  matching setupFrameBuffer's setTextureWrapping(1). */
    protected int textureWrapModeGL(Meter meter) {
        return 33648; // GL_MIRRORED_REPEAT
    }

    public DummyElement() {
        super(4, 1.0f, 1.0f);
        this.vpMatTmp = new VMatrix();

        initCustomShader();

        initCustomValues();
        this.shaderOnBindAction = new Action3<RenderState, VShaderProgram, RenderPassData>() { // from class: com.daaw.avee.comp.Visualizer.Elements.DummyElement.2
            @Override // com.daaw.avee.Common.Action3
            public void onInvoke(RenderState renderState, VShaderProgram vShaderProgram, RenderPassData renderPassData) {
                vShaderProgram.setUniformMatrix("u_projView", false, DummyElement.this.vpMatTmp.getObj());
                // vShaderProgram.setUniformf("u_value1", DummyElement.this.u_value1.getValueAsFloat(renderState.getRes().getMeter()));´

                Meter meter = renderState.getRes().getMeter();
                // vShaderProgram.setUniformf("u_value1", DummyElement.this.u_value1.getValueAsFloat(meter));

                for (String propertyName : DummyElement.this.u_values.keySet()) {
                    String uniformName = "u_" + propertyName;
                    float value = u_values.get(propertyName).getValueAsFloat(meter);
                    vShaderProgram.setUniformf(uniformName, value);
                }
                DummyElement.this.bindExtraUniforms(renderState, vShaderProgram);

            }
        };
        setBlendMode(4);
        setScale(1.0f, 1.0f);
        this.targetImageLoader = new ElementImageLoader(new ElementImageLoader.IOnNeedReCreateGLResources() { // from class: com.daaw.avee.comp.Visualizer.Elements.DummyElement.1
            @Override // com.daaw.avee.comp.Visualizer.Elements.Base.ElementImageLoader.IOnNeedReCreateGLResources
            public void markNeedReCreateGLResources() {
                DummyElement.this.markNeedReCreateGLResourcesDontOverride();
            }
        }, null, null, null);
        setTargetImage("composition:1");
    }

    public void setTargetImage(String str) {
        this.targetImageLoader.setCustomImage(str);
    }

    public String getTargetImage() {
        return this.targetImageLoader.getCustomImagePath();
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void onApplyCustomization(CustomPropertiesList customPropertiesList) {
        super.onApplyCustomization(customPropertiesList);
        super.onApplyCustomizationAdditional(customPropertiesList);
        setTargetImage(customPropertiesList.getPropertyString("TargetImage", "composition:1"));
        String v = customPropertiesList.getPropertyString("shaderVertex", "");
        if (v == null || v.isEmpty()) {
            v = customPropertiesList.getPropertyString("ShaderVertex", this.shaderVert);
        }
        this.shaderVert = v;
        String f = customPropertiesList.getPropertyString("shaderFragment", "");
        if (f == null || f.isEmpty()) {
            f = customPropertiesList.getPropertyString("ShaderFrag", this.shaderFrag);
        }
        this.shaderFrag = f;
        for (String propertyName : u_values.keySet()) {
            MVariableFloat variableFloat = customPropertiesList.getPropertyMVariableFloat(propertyName, u_values.get(propertyName));
            u_values.put(propertyName, variableFloat);
        }
        this.reloadShader = true;
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void onReadCustomization(CustomPropertiesList customPropertiesList, IDependencyResourceCounter iDependencyResourceCounter) {
        super.onReadCustomization(customPropertiesList, iDependencyResourceCounter);
        super.onReadCustomizationAdditional(customPropertiesList);
        customPropertiesList.setCustomizationName("Dummy Element");
        iDependencyResourceCounter.PutDependencyResourceName(getTargetImage());
        customPropertiesList.putPropertyStringAsImage("TargetImage", getTargetImage(), "1_appearance", internalImages);
        
        if (isShaderEditable()) {
            customPropertiesList.putPropertyStringAsTxtPr("shaderFragment", this.shaderFrag, "shader");
            customPropertiesList.putPropertyStringAsTxtPr("shaderVertex", this.shaderVert, "shader");
        }

        for (String propertyName : u_values.keySet()) {
            float[] properties = valueProperties.get(propertyName);
            // float defaultValue = properties[0];
            float minValue = properties[1];
            float maxValue = properties[2];
    
            customPropertiesList.putPropertyMVariableFloat(propertyName, u_values.get(propertyName), "variables", minValue, maxValue);
        }
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void markNeedReCreateGLResources() {
        super.markNeedReCreateGLResources();
        ElementImageLoader elementImageLoader = this.targetImageLoader;
        if (elementImageLoader != null) {
            elementImageLoader.markNeedReCreateGLResources();
        }
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void onDestroyGLResources(RenderState renderState) {
        super.onDestroyGLResources(renderState);
        ElementImageLoader elementImageLoader = this.targetImageLoader;
        if (elementImageLoader != null) {
            elementImageLoader.onDestroyGLResources(renderState);
        }
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public boolean onCreateGLResources(RenderState renderState) {
        this.targetImageLoader.onCreateGLResources(renderState, measureDrawRectMaxScaleValues(renderState.res.meter), 0);
        return super.onCreateGLResources(renderState);
    }

    /* JADX INFO: Access modifiers changed from: protected */
    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void onCreateGradualGLResources(RenderState renderState, int i) {
        this.targetImageLoader.onCreateGradualGLResources(renderState, i);
        super.onCreateGradualGLResources(renderState, i);
    }

    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
    public void onEarlyUpdate(IRenderState iRenderState, FrameBuffer frameBuffer, ICompositionDependencies iCompositionDependencies) {
        super.onEarlyUpdate(iRenderState, frameBuffer, iCompositionDependencies);
        this.targetImageLoader.onEarlyUpdate(iRenderState, frameBuffer, iCompositionDependencies);
    }

    @Override // com.daaw.avee.comp.Visualizer.Elements.Base.Element
     public void onRender(RenderState renderState, FrameBuffer frameBuffer) {
        this.targetImageLoader.onRender(renderState, frameBuffer);
        IAtlasTexture texture = this.targetImageLoader.getTexture(renderState);
        if (texture == null) {
            super.onRender(renderState, frameBuffer);
            return;
        }
        onRenderCheckResources(renderState);
        RectF measureDrawRect = measureDrawRect(renderState.getRes().getMeter());
        createRotationAndVpMat(renderState, this.vpMatTmp, measureDrawRect.centerX(), measureDrawRect.centerY(), measureDrawRot(renderState.getRes().getMeter()));
        setupFrameBuffer(renderState);
        super.onRender(renderState, frameBuffer);
        RenderState.RenderResources renderResources = renderState.res;

        if (this.loadedShader == null || this.reloadShader) {
            this.reloadShader = false;
            this.loadedShader = renderResources.safeDisposeShader(this.loadedShader);
            this.loadedShader = renderResources.loadShaderFromString(this.shaderVert, this.shaderFrag);
            tlog.d("shaderReload");
        }
        VShaderProgram vShaderProgram = this.loadedShader;
        renderState.bindFrameBuffer(frameBuffer);
        if (texture.getTexture2D() != null) {
            texture.getTexture2D().getTexture().bind();
            int wrap = textureWrapModeGL(renderState.getRes().getMeter());
            GLES20.glTexParameteri(3553, 10242, wrap);
            GLES20.glTexParameteri(3553, 10243, wrap);
        }
        // Port bug fix: drawFullscreenQuad draws a screen-sized quad at
        // (left, top), shifting/clipping the composition texture offscreen
        // for scaled elements (e.g. FOV scale 0.5) -> black output.
        // Draw exactly the element rect instead.
        renderState.res.getBufferRenderer().drawRectangleWHBottom(renderState,
                measureDrawRect.left, measureDrawRect.top, 0.0f,
                measureDrawRect.width(), measureDrawRect.height(), -1,
                Vec2f.zero(), Vec2f.one(),
                new RenderPassData(getBlendMode(), texture, this.loadedShader != null ? renderResources.createCustomShaderBinder(this.loadedShader) : null, this.shaderOnBindAction, 2), true);
    }


    /** Draw TargetImage composition texture over the element rect with the
     *  default buffer shader (no custom shader / vp matrix). Used by
     *  FOV/Liquify whose custom-shader path rendered black in this port. */
    public void renderTargetComposition(RenderState renderState, FrameBuffer frameBuffer) {
        this.targetImageLoader.onRender(renderState, frameBuffer);
        IAtlasTexture texture = this.targetImageLoader.getTexture(renderState);
        if (texture == null) {
            super.onRender(renderState, frameBuffer);
            return;
        }
        onRenderCheckResources(renderState);
        RectF rect = measureDrawRect(renderState.getRes().getMeter());
        createRotationAndVpMat(renderState, this.vpMatTmp, rect.centerX(), rect.centerY(),
                measureDrawRot(renderState.getRes().getMeter()));
        setupFrameBuffer(renderState);
        super.onRender(renderState, frameBuffer);
        if (Boolean.getBoolean("avee.debugComps")) {
            System.err.println("renderTarget texId=" + (texture.getTexture2D() != null ? texture.getTexture2D().getTexture().getID() : -1) + " " + getElementTypeName() + " rect=" + rect.left + "," + rect.top
                    + " " + rect.width() + "x" + rect.height() + " tex=" + texture.getWidth() + "x" + texture.getHeight()
                    + " blend=" + getBlendMode() + " screen=" + renderState.getScreenWidth() + "x" + renderState.getScreenHeight());
        }
        // The dependency compositions rendered into their own FBOs; the
        // destination framebuffer must be rebound before drawing, and the
        // queued quad flushed (z=true) before capture reads the texture.
        renderState.bindFrameBuffer(frameBuffer);
        if (texture.getTexture2D() != null) {
            texture.getTexture2D().getTexture().bind();
            GLES20.glTexParameteri(3553, 10241, 9729);
            GLES20.glTexParameteri(3553, 10240, 9729);
            int wrap = textureWrapModeGL(renderState.getRes().getMeter());
            GLES20.glTexParameteri(3553, 10242, wrap);
            GLES20.glTexParameteri(3553, 10243, wrap);
        }
        renderState.res.getBufferRenderer().drawRectangleWHBottom(renderState,
                rect.left, rect.top, 0.0f, rect.width(), rect.height(), -1,
                Vec2f.zero(), Vec2f.one(),
                new RenderPassData((Boolean.getBoolean("avee.debugWhite") || Boolean.getBoolean("avee.debugOver")) ? 3 : getBlendMode(),
                        Boolean.getBoolean("avee.debugWhite") ? renderState.res.getAtlasTexWhite() : texture, null, null, 2), true);
        if (Boolean.getBoolean("avee.debugComps")) {
            int dw = frameBuffer != null ? frameBuffer.getWidth() : renderState.getScreenWidth();
            int dh = frameBuffer != null ? frameBuffer.getHeight() : renderState.getScreenHeight();
            java.nio.ByteBuffer px = java.nio.ByteBuffer.allocateDirect(dw * dh * 4);
            GLES20.glReadPixels(0, 0, dw, dh, 6408, 5121, px);
            long sum = 0;
            for (int k = 0; k < px.capacity(); k += 16) {
                sum += ((px.get(k) & 0xff) + (px.get(k + 1) & 0xff) + (px.get(k + 2) & 0xff)) / 3;
            }
            System.err.println("afterQuad " + getElementTypeName() + " destMean=" + (sum / Math.max(1, px.capacity() / 16))
                    + " fb=" + dw + "x" + dh + " nullFb=" + (frameBuffer == null));
        }
    }

    private void setupFrameBuffer(RenderState renderState) {
        GLES20.glTexParameteri(3553, 10241, 9729);
        GLES20.glTexParameteri(3553, 10240, 9729);
        renderState.setTextureWrapping(1);
    }
}
