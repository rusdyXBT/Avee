package com.daaw.avee.comp.Visualizer.Elements;

import android.content.res.Resources;
import com.daaw.avee.Common.UtilsFileSys;
import com.daaw.avee.PlayerCore;
import com.daaw.avee.R;
import com.daaw.avee.comp.Visualizer.CustomPropertiesList;
import com.daaw.avee.comp.Visualizer.Elements.Base.MVariableFloat;
import com.daaw.avee.comp.Visualizer.Graphic.RenderState;
import com.daaw.avee.comp.Visualizer.Graphic.VShaderProgram;
import com.daaw.avee.comp.Visualizer.Meter;

/**
 * FOV effect (Cubiq / Avee RE mod templates).
 * Fragment shader and uniform names (u_scale, u_curvature, u_aspectRatio,
 * u_repeatTexture) reproduced exactly from Avee Player RE
 * (cbq.mod.aveee) classes.dex string table. Template properties
 * curvature/scale/aspectRatio/repeatTexture are MVariableFloats; "scale"
 * here is the shader uniform, not the element rect (rect stays full).
 */
public class FovElement extends DummyElement {
    public static final String typeName = "FOV";

    private MVariableFloat curvature = MVariableFloat.CreateConstantFloat(0.5f);
    private MVariableFloat scaleVar = MVariableFloat.CreateConstantFloat(0.5f);
    private MVariableFloat aspectRatio = MVariableFloat.CreateConstantFloat(1.0f);
    private MVariableFloat repeatTexture = MVariableFloat.CreateConstantFloat(1.0f);

    private static final String FRAG = """
precision mediump float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;

varying vec2 vTexCoord;
uniform sampler2D u_texture;

uniform float u_scale;
uniform float u_curvature;
uniform float u_aspectRatio;
uniform float u_repeatTexture;

#define REPEAT_TEXTURE !floatToBool(u_repeatTexture)

bool floatToBool(float f) { return f > 0.5; }

vec2 GLCoord2TextureCoord(vec2 glCoord) {
    return glCoord * vec2(1.0, -1.0) / 2.0 +vec2(0.5);
}
void main() {

    vec2 vPosition = (vTexCoord - vec2(0.5));
    vPosition.y *= -1.0;

    float b = 1280./720.;
    float scale = u_scale; // Set your uniform value here

    float _A = 2.0;
    float _B = b;
    float _F = u_curvature*4.;
    float L = length(vec3(vPosition.xy / scale, _F));

    vec2 vMapping = vPosition.xy * _F / L;
    vMapping = vMapping * vec2(u_aspectRatio, 1.);

    vMapping = GLCoord2TextureCoord(vMapping / scale);

    vec4 textureColor = texture2D(u_texture, vMapping);

    // if (vMapping.x > 0.99 || vMapping.x < 0.01 || vMapping.y > 0.99 || vMapping.y < 0.01) {
    //     textureColor = vec4(0.0, 0.0, 0.0, 1.0);
    // }

    gl_FragColor = textureColor;



    vec4 image2 = texture2D(u_texture, vMapping);
    
    if (REPEAT_TEXTURE &&
        (vMapping.x > 0.99 || vMapping.x < 0.01 || vMapping.y > 0.99 || vMapping.y < 0.01)) {
        image2 = vec4(0.0);
    }
    
    gl_FragColor = image2;
}
""";

    @Override
    public String getElementTypeName() {
        return typeName;
    }

    @Override
    public void initCustomShader() {
        Resources resources = PlayerCore.s().getAppContext().getResources();
        this.shaderVert = UtilsFileSys.readResource(resources, R.raw.buffer_vert);
        this.shaderFrag = FRAG;
    }

    @Override
    public boolean isShaderEditable() {
        return false;
    }

    @Override
    protected void bindExtraUniforms(RenderState renderState, VShaderProgram program) {
        Meter meter = renderState.getRes().getMeter();
        float scale = scaleVar.getValueAsFloat(meter);
        if (Math.abs(scale) < 1e-4f) scale = 0.5f;
        program.setUniformf("u_scale", scale);
        program.setUniformf("u_curvature", curvature.getValueAsFloat(meter));
        program.setUniformf("u_aspectRatio", aspectRatio.getValueAsFloat(meter));
        program.setUniformf("u_repeatTexture", repeatTexture.getValueAsFloat(meter));
    }

    @Override
    protected int textureWrapModeGL(Meter meter) {
        // repeatTexture=1: shader samples may leave 0..1 and must repeat;
        // repeatTexture=0: shader blacks the border, clamp is enough.
        return repeatTexture.getValueAsFloat(meter) > 0.5f ? 10497 : 33071;
    }

    @Override
    public void onApplyCustomization(CustomPropertiesList customPropertiesList) {
        super.onApplyCustomization(customPropertiesList);
        curvature = customPropertiesList.getPropertyMVariableFloat(
                "curvature", MVariableFloat.CreateConstantFloat(0.5f));
        scaleVar = customPropertiesList.getPropertyMVariableFloat(
                "scale", MVariableFloat.CreateConstantFloat(0.5f));
        aspectRatio = customPropertiesList.getPropertyMVariableFloat(
                "aspectRatio", MVariableFloat.CreateConstantFloat(1.0f));
        repeatTexture = customPropertiesList.getPropertyMVariableFloat(
                "repeatTexture", MVariableFloat.CreateConstantFloat(1.0f));
        // "scale" property is the shader uniform above; element rect full.
        setScale(1.0f, 1.0f);
        initCustomShader();
        this.reloadShader = true;
    }

    @Override
    public void onReadCustomization(CustomPropertiesList customPropertiesList,
                                       com.daaw.avee.comp.Visualizer.IDependencyResourceCounter counter) {
        super.onReadCustomization(customPropertiesList, counter);
        customPropertiesList.setCustomizationName("FOV");
    }
}
