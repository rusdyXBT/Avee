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
import java.util.HashMap;
import java.util.Map;

/**
 * Avee RE Player (cbq.mod.aveee) Cubiq effect elements.
 * Fragment shaders reproduced exactly from the RE APK classes.dex
 * string table (only a precision/varying header is added where the
 * original string omitted it). Uniform u_xxx is bound from the
 * template MVariableFloat property "xxx" when present, otherwise a
 * sensible default. u_aspectRatio/u_textureAspect are derived from
 * the render size, u_time from total frame time, resolution from
 * the render size. Unknown element types fall back to Generic
 * passthrough (see ElementsFactory) so a template never goes black
 * just because an element type is unrecognised.
 */
public class ReEffectElements {
    public static class Base extends DummyElement {
        private final String typeName;
        private final String frag;
        private final Object[][] defaults;
        private final Map<String, MVariableFloat> vars = new HashMap<>();

        protected Base(String typeName, String frag, Object[][] defaults) {
            this.typeName = typeName;
            this.frag = frag;
            this.defaults = defaults;
            for (Object[] d : defaults) {
                vars.put((String) d[0], MVariableFloat.CreateConstantFloat((Float) d[1]));
            }
        }

        @Override public String getElementTypeName() { return typeName; }

        @Override public void initCustomShader() {
            if (frag == null) { super.initCustomShader(); return; }
            Resources resources = PlayerCore.s().getAppContext().getResources();
            this.shaderVert = UtilsFileSys.readResource(resources, R.raw.buffer_vert);
            this.shaderFrag = frag;
        }

        @Override public boolean isShaderEditable() { return false; }

        @Override
        protected void bindExtraUniforms(RenderState renderState, VShaderProgram program) {
            Meter meter = renderState.getRes().getMeter();
            float w = renderState.getScreenWidth();
            float h = renderState.getScreenHeight();
            float aspect = h > 0 ? w / h : 1.0f;
            for (Map.Entry<String, MVariableFloat> e : vars.entrySet()) {
                program.setUniformf("u_" + e.getKey(), e.getValue().getValueAsFloat(meter));
            }
            program.setUniformf("u_aspectRatio", aspect);
            program.setUniformf("u_textureAspect", aspect);
            program.setUniformf("u_time", renderState.getTotalFrameTimeF());
            program.setUniformf("resolution", w, h);
        }

        @Override
        public void onApplyCustomization(CustomPropertiesList list) {
            super.onApplyCustomization(list);
            for (Object[] d : defaults) {
                String key = (String) d[0];
                // Only override the default when the template actually
                // carries the property (type string non-empty).
                String type = list.getPropertyType(key);
                if (type != null && !type.isEmpty()) {
                    if (type.startsWith("mvar")) {
                        vars.put(key, list.getPropertyMVariableFloat(key,
                                MVariableFloat.CreateConstantFloat((Float) d[1])));
                    } else {
                        vars.put(key, MVariableFloat.CreateConstantFloat(
                                list.getPropertyFloat(key, (Float) d[1])));
                    }
                }
            }
            if (frag != null) {
                initCustomShader();
                this.reloadShader = true;
            }
        }

        @Override
        public void onReadCustomization(CustomPropertiesList list,
                com.daaw.avee.comp.Visualizer.IDependencyResourceCounter counter) {
            super.onReadCustomization(list, counter);
            list.setCustomizationName(typeName);
        }
    }

    /** Unknown RE/future element: render its TargetImage composition
     *  (or album art) instead of dropping the layer to black. */
    public static class Generic extends Base {
        public Generic() { super("GenericEffect", null, new Object[0][]); }
        @Override public void onRender(RenderState renderState,
                mdesl.graphics.glutils.FrameBuffer frameBuffer) {
            renderTargetComposition(renderState, frameBuffer);
        }
    }

    public static class BulgePinchEffect extends Base {
        public BulgePinchEffect() { super("BulgePinchEffect", """
// BulgePinch - Cubified xd 
// original from pixiJS : https://github.com/pixijs/filters/blob/main/filters/bulge-pinch/src/bulgePinch.frag


precision mediump float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;



uniform float u_radius;
uniform float u_strength;
uniform float u_centerX;
uniform float u_centerY;
uniform float u_aspectRatio;

uniform sampler2D u_texture;
varying vec2 vTexCoord;


void main()
{
    vec2 center = (vec2(u_centerX,u_centerY) + 1.0)/2.0;
    float strength = u_strength * 2.;
    vec2 uv = vTexCoord.xy - center;
    float distance = length(uv* vec2(u_aspectRatio, 1.));
    if (distance < u_radius) {
        float percent = distance / u_radius;
        if (strength > 0.0) {
            uv *= mix(1.0, smoothstep(0.0, u_radius / distance, percent), strength * 0.75);
        } else {
            uv *= mix(1.0, pow(percent, 1.0 + strength * 0.75) * u_radius / distance, 1.0 - percent);
        }
    }
    uv += center;
    vec2 clampedCoord = clamp(uv, 0.0, 1.0);
    vec4 color = texture2D(u_texture, clampedCoord);
    if (uv != clampedCoord) {
        color *= max(0.0, 1.0 - length(uv - clampedCoord));
    }

    gl_FragColor = color;
}
""", new Object[][]{{"radius", 0.5f},{"strength", 0.5f},{"centerX", 0f},{"centerY", 0f}}); }
    }

    public static class Box3D extends Base {
        public Box3D() { super("Box3D", """
// Cubiq - 3d
precision highp float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;

#define texture texture2D
#define iResolution vec2(640., 480.)

#define fragColor gl_FragColor
#define fragCoord gl_FragCoord.xy



//'in' attributes from our vertex shader
//varying vec4 vColor;
varying vec2 vTexCoord;

//declare uniforms
uniform sampler2D u_texture;

#define iChannel0 u_texture 

uniform float u_cubeRotX;     
uniform float u_cubeRotY;     
uniform float u_cubeRotZ;     
uniform float u_controlCubeRot;
uniform float u_cubeTransX;   
uniform float u_cubeTransY;   
uniform float u_cubeTransZ;   
uniform float u_scaleX;       
uniform float u_scaleY;       
uniform float u_scaleZ;       
uniform float u_camRotX;      
uniform float u_camRotY;      
uniform float u_camRotZ;      
uniform float u_controlCamRot;
uniform float u_aspectRatio;  

uniform float u_cubeTextureScale;   
uniform float u_cameraDistance; 
uniform float u_cameraPosX;     
uniform float u_cameraPosY;     
uniform float u_cameraPosZ;     
uniform float u_cameraTargetX;  
uniform float u_cameraTargetY;  
uniform float u_cameraTargetZ;  
uniform float u_cameraFov;      

uniform float u_splitTextures;      
uniform float u_textureAspect; // textureAspect     
uniform float u_planeTextureScale;      
uniform float u_value4;      
uniform float u_value5;      

uniform float u_postFX;
uniform float u_shadow;
uniform float u_showPlane;
uniform float u_showCube;
uniform float u_planeInfinite;

#define SPLIT_TEXTURE floatToBool(u_splitTextures)

#define POSTFX floatToBool(u_postFX)
#define SHADOW floatToBool(u_shadow)

#define PLANE floatToBool(u_showPlane)
#define LIMIT_PLANE floatToBool(u_planeInfinite)

#define CUBE floatToBool(u_showCube)

#define ENV !true


// Ray-Box intersection, by convertig the ray to the local space of the box.
//
// If this was used to raytace many equally oriented boxes (say you are traversing
// a BVH), then the transformations in line 34 and 35 could be skipped, as well as
// the normal computation in line 50. One over the ray direction is usually accessible
// as well in raytracers, so the division would go away in real world applications.


// List of ray-surface intersectors at https://www.shadertoy.com/playlist/l3dXRf
//
// and https://iquilezles.org/articles/intersectors


// Other Box functions (https://iquilezles.org/articles/boxfunctions)
//
// Intersection:     https://www.shadertoy.com/view/ld23DV
// Occlusion:        https://www.shadertoy.com/view/4sSXDV
// Occlusion:        https://www.shadertoy.com/view/4djXDy
// Density:          https://www.shadertoy.com/view/Ml3GR8
// Fake soft shadow: https://www.shadertoy.com/view/WslGz4
// Gradient:         https://www.shadertoy.com/view/wlcXD2


bool floatToBool(float f) { return f > 0.5; }

// https://iquilezles.org/articles/boxfunctions
vec4 iBox( in vec3 ro, in vec3 rd, in mat4 txx, in mat4 txi, in vec3 rad ) 
{
    // convert from ray to box space
	vec3 rdd = (txx*vec4(rd,0.0)).xyz;
	vec3 roo = (txx*vec4(ro,1.0)).xyz;

	// ray-box intersection in box space
    vec3 m = 1.0/rdd;
    #if 1
    vec3 n = m*roo;
    vec3 k = abs(m)*rad;
    vec3 t1 = -n - k;
    vec3 t2 = -n + k;
	#else
    // more robust
    vec3 k = vec3(rdd.x>=0.0?rad.x:-rad.x, rdd.y>=0.0?rad.y:-rad.y, rdd.z>=0.0?rad.z:-rad.z);
    vec3 t1 = (-roo - k)*m;
    vec3 t2 = (-roo + k)*m;
    #endif
    float tN = max(max(t1.x,t1.y),t1.z);
    float tF = min(min(t2.x,t2.y),t2.z);
    
    // no intersection
	if( tN>tF || tF<0.0 ) return vec4(-1.0);

    #if 1
    // this works as long as the ray origin is not inside the box
    vec4 res = vec4(tN, step(tN,t1) );
    #else
    // use this instead if your rays origin can be inside the box
    vec4 res = (tN>0.0) ? vec4( tN, step(vec3(tN),t1)) :
                          vec4( tF, step(t2,vec3(tF)));
    #endif
    
    // add sign to normal and convert to ray space
	res.yzw = (txi * vec4(-sign(rdd)*res.yzw,0.0)).xyz;

	return res;
}


// https://iquilezles.org/articles/boxfunctions
float sBox( in vec3 ro, in vec3 rd, in mat4 txx, in vec3 rad ) 
{
	vec3 rdd = (txx*vec4(rd,0.0)).xyz;
	vec3 roo = (txx*vec4(ro,1.0)).xyz;

    vec3 m = 1.0/rdd;
    vec3 n = m*roo;
    vec3 k = abs(m)*rad;
	
    vec3 t1 = -n - k;
    vec3 t2 = -n + k;

	float tN = max( max( t1.x, t1.y ), t1.z );
	float tF = min( min( t2.x, t2.y ), t2.z );
	if( tN > tF || tF < 0.0) return -1.0;
	
	return tN;
}


//-----------------------------------------------------------------------------------------

mat4 rotationAxisAngle( vec3 v, float angle )
{
    float s = sin( angle );
    float c = cos( angle );
    float ic = 1.0 - c;

    return mat4( v.x*v.x*ic + c,     v.y*v.x*ic - s*v.z, v.z*v.x*ic + s*v.y, 0.0,
                 v.x*v.y*ic + s*v.z, v.y*v.y*ic + c,     v.z*v.y*ic - s*v.x, 0.0,
                 v.x*v.z*ic - s*v.y, v.y*v.z*ic + s*v.x, v.z*v.z*ic + c,     0.0,
			     0.0,                0.0,                0.0,                1.0 );
}

mat4 translate( float x, float y, float z )
{
    return mat4( 1.0, 0.0, 0.0, 0.0,
				 0.0, 1.0, 0.0, 0.0,
				 0.0, 0.0, 1.0, 0.0,
				 x,   y,   z,   1.0 );
}

mat4 translate( vec3 v )
{
    return translate( v.x, v.y, v.z );
}
 
mat4 inverse( in mat4 m )
{
	return mat4(
        m[0][0], m[1][0], m[2][0], 0.0,
        m[0][1], m[1][1], m[2][1], 0.0,
        m[0][2], m[1][2], m[2][2], 0.0,
        -dot(m[0].xyz,m[3].xyz),
        -dot(m[1].xyz,m[3].xyz), 
        -dot(m[2].xyz,m[3].xyz),
        1.0 );
}//*/

void main()
{
	vec2 p = vTexCoord * 2.0 - 1.0;
    p.x *= u_aspectRatio;

     // camera movement	
	float an = 0.4*u_controlCamRot;
	vec3 ro = vec3(
        (u_cameraPosX+u_cameraDistance*cos(an*u_camRotX+0.001)), 
        (u_cameraPosY+u_cameraDistance*(sin(an*u_camRotY)+1.)/2.), 
        (u_cameraPosZ+u_cameraDistance*sin(an*u_camRotZ))
    ) * 10.; // cam pos xyz
    vec3 ta = vec3( u_cameraTargetX, u_cameraTargetY, u_cameraTargetZ ) * 5.;
    // camera matrix
    vec3 ww = normalize( ta - ro );
    vec3 uu = normalize( cross(ww,vec3(0.0,1.0,0.0) ) );
    vec3 vv = normalize( cross(uu,ww));
	// create view ray
	vec3 rd = normalize( p.x*uu + p.y*vv + u_cameraFov*10.*ww );

    // rotate and translate box	
	mat4 rot = rotationAxisAngle( normalize(vec3(u_cubeRotX,u_cubeRotY,u_cubeRotZ)), u_controlCubeRot );
	
    mat4 tra = translate( vec3(u_cubeTransX, u_cubeTransY, u_cubeTransZ) * 5. );
    vec3 box = vec3(u_scaleX,u_scaleY,u_scaleZ);
    
	mat4 txi = tra * rot; 
	mat4 txx = inverse( txi );

    // raytrace
	float tmin = 100000.0;
	vec3  nor = vec3(0.0);
	vec3  pos = vec3(0.0);
	
	// raytrace-plane
	float oid = 0.0;
	
    if (PLANE) {
    ///*
    
    float h = (-0.0-ro.y)/rd.y;
	if( h>0.0 ) 
	{ 
		tmin = h; 
		nor = vec3(0.0,1.0,0.0); 
		oid = 1.0;
	}
    }
    
    //*/

	// raytrace box
    
    
	vec4 res = iBox( ro, rd, txx, txi, box);
	
    if (CUBE) {
    
    if( res.x>0.0 && res.x<tmin )
	{
		tmin = res.x; 
		nor = res.yzw;
		oid = 2.0;
	}
    
    }

    // shading/lighting	
	vec4 col;
    if (ENV) col.xyz = vec3(0.6,0.75,0.85) - 0.97*rd.y;
    
	if( tmin<100.0 )
	{
		pos = ro + tmin*rd;
		
        // material
		float occ = 1.0;
		vec4  mate = vec4(1.0);

        vec2 aspect = vec2(u_textureAspect, 1.);

        float cts = u_cubeTextureScale;
        float pts = u_planeTextureScale;

        float displacement = 0.0;

        float splits = 1.;

        if (SPLIT_TEXTURE) {
                cts = 0.5;
                pts = 0.5;
                aspect = vec2(1., 1.);
                displacement = 0.25; // 0.25
                splits = 0.5;
        }

        vec2 disX = vec2(1., 1.) * displacement + 0.5;
        vec2 disY = vec2(1.,-1.) * displacement + 0.5;
        vec2 disZ = vec2(-1.,1.) * displacement + 0.5;

        vec2 s = aspect*cts;

		if( oid<1.5 ) // plane
		{
		    // vec2 myuv = vec2(-u_value2,-u_value2)+0.5+0.25*pos.xz*u_textureScale;
		    vec2 myuv = 0.5+0.25*pos.xz*aspect*pts;
            
            mate = vec4(vec3(0.35),1.)*texture2D( iChannel0, mod(myuv*splits, vec2(splits) ));
            
            
            if (
                !LIMIT_PLANE && 
                (myuv.x >= 1. || myuv.x <= 0. || myuv.y >= 1. || myuv.y <= 0.)
            ) mate = vec4(0.);
            
            
			occ = 0.2 + 0.8*smoothstep( 0.0, 1.5, length(pos.xz) );
		}
		else // box
		{
            // recover box space data (we want to do shading in object space)			
		    vec3 opos = (txx*vec4(pos,1.0)).xyz;
			vec3 onor = (txx*vec4(nor,0.0)).xyz;

            

		    mate = abs(onor.x)*texture2D( iChannel0, disX+s*opos.yz ) + 
                   abs(onor.y)*texture2D( iChannel0, disY+s*opos.xz ) + 
                   abs(onor.z)*texture2D( iChannel0, disZ+s*opos.xy );
			mate.xyz *= 0.35;
            occ = 0.6 + 0.4*nor.y;
		}		
		
        col = mate;
        
        if (POSTFX) {
        
        ///*
        
        // lighting
        vec3  lig = normalize(vec3(0.8,0.4,-0.6));
        float dif = clamp( dot(nor,lig), 0.0, 1.0 );
        vec3  hal = normalize(lig-rd);
        float sha = 1.0;
        if (SHADOW) sha = step( iBox( pos+0.001*nor, lig, txx, txi, box ).x, 0.0 );
        float amb = 0.6 + 0.4*nor.y;
        float bou = clamp(0.3-0.7*nor.y,0.0,1.0);
        float spe = clamp(dot(nor,hal),0.0,1.0);
        
        
        col.xyz  = 4.0*vec3(1.00,0.80,0.60)*dif;
        if (SHADOW) col.xyz *= sha;
        col.xyz += 2.0*vec3(0.20,0.30,0.40)*amb;
        col.xyz += 2.0*vec3(0.30,0.20,0.10)*bou;
        col *= mate;            
        col.xyz += 0.3*pow(spe,8.0)*dif*sha*(0.04+0.96*pow(clamp(dot(lig,hal),0.0,1.0),5.0));
        //col = mix( col, vec3(0.6,0.7,0.8), 1.0-exp(-0.001*tmin*tmin) ); //fog
        
        //*/
        
        }
        
	}
	
    // vignetting        
    col.xyz *= 1.0 - 0.1*dot(p,p);

    // gamma
    col.xyz = pow( col.xyz, vec3(0.45) );
    
	// grading
    col.xyz = clamp(col.xyz,0.0,1.0);
    col.xyz = col.xyz*col.xyz*(3.0-2.0*col.xyz);
    
    //col.xyz = post;

	fragColor = vec4(col);
}


// The MIT License
// Copyright © 2014 Inigo Quilez
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the 'Software'), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED 'AS IS', WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
""", new Object[][]{{"cubeRotX", 0f},{"cubeRotY", 0f},{"cubeRotZ", 0f},{"controlCubeRot", 0f},{"cubeTransX", 0f},{"cubeTransY", 0f},{"cubeTransZ", 0f},{"scaleX", 2f},{"scaleY", 2f},{"scaleZ", 2f},{"camRotX", 0f},{"camRotY", 0f},{"camRotZ", 0f},{"controlCamRot", 0f},{"cubeTextureScale", 1f},{"cameraDistance", 0.5f},{"cameraPosX", 0f},{"cameraPosY", 0f},{"cameraPosZ", 0f},{"cameraTargetX", 0f},{"cameraTargetY", 0f},{"cameraTargetZ", 0f},{"cameraFov", 0.5f},{"splitTextures", 0f},{"planeTextureScale", 1f},{"postFX", 0f},{"shadow", 1f},{"showPlane", 1f},{"showCube", 1f},{"planeInfinite", 0f}}); }
    }

    public static class PixelEffect extends Base {
        public PixelEffect() { super("PixelEffect", """
precision mediump float;
// Cubiq - Pixel shader

uniform sampler2D u_texture;
uniform float u_amount;
uniform float u_aspectRatio;
uniform vec2 resolution;
varying vec2 vTexCoord;
  
  void main() {
    vec2 resolution = vec2(u_aspectRatio* 2., 1.);
    vec2 coordinates = vTexCoord;
    float amount = u_amount/10.;
    vec2 pixelSize = vec2(amount/resolution.x, amount/resolution.y);
    vec2 position = (pixelSize.x == 0.) ? vTexCoord : floor(coordinates/pixelSize)*pixelSize;

    vec4 finalColor = texture2D(u_texture, position);
    gl_FragColor = finalColor;
}
""", new Object[][]{{"amount", 0.5f}}); }
    }

    public static class Spherify extends Base {
        public Spherify() { super("Spherify", """
// Cubiq - Spherify
precision highp float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;



float focalLength = 50.0;
float sphereRotation = 0.;


varying vec2 vTexCoord;

uniform sampler2D u_texture;
uniform float u_radius;
uniform float u_rotation;
uniform float u_aspectRatio;
uniform float u_textureAspect;
uniform float u_camDistance;

const int MAX_STEPS = 500;
const float MAX_TRACE_DISTANCE = 1000.0;
const float MIN_HIT_DISTANCE = 0.001;

#define PI 3.1415 
#define TWO_PI (PI*2.0)

int floatToInt(float f) { return int(f); }

vec3 rotatePointAbout(in vec3 p, in vec3 o, in float r) {
    float cosTheta = cos(r);
    float sinTheta = sin(r);
    vec3 relativePosition = p - o;
    vec3 rotatedPoint = vec3(relativePosition.x * cosTheta + relativePosition.z * sinTheta, relativePosition.y, relativePosition.x * sinTheta - relativePosition.z * cosTheta);
    return rotatedPoint + o;
}

float sdSphere(in vec3 p, in vec3 o, in float r) {
    return length(p - o) - r;
}

vec4 rayMarch(in vec3 ro, in vec3 rd) {
    float distanceTraveled = 0.0;
    for (int iterations=0; iterations < MAX_STEPS; ++iterations) {
        vec3 sphereOrigin = vec3(0.0, 0.0, -1000.0*u_camDistance);
        float sphereRadius = u_radius*4.0;
        vec3 currentPosition = ro + rd * distanceTraveled;
        vec3 relativePosition = rotatePointAbout(currentPosition, sphereOrigin, sphereRotation);
        float distanceToClosest = sdSphere(relativePosition, sphereOrigin, sphereRadius);
        if (distanceToClosest < MIN_HIT_DISTANCE) {
            relativePosition -= sphereOrigin;
            vec3 normal = normalize(currentPosition - sphereOrigin);
            float phi = atan(relativePosition.z, relativePosition.x);
            float theta = atan(relativePosition.y, sqrt(pow(relativePosition.z, 2.0) + pow(relativePosition.x, 2.0)));
            vec2 uv = vec2((phi + PI) / TWO_PI, (theta + PI/2.) / PI);
            vec4 color = texture2D(u_texture, uv*vec2(u_textureAspect*2.,1.));
            
            return color;
        }
        if (distanceTraveled > MAX_TRACE_DISTANCE) {
            break;
        }
        distanceTraveled += distanceToClosest;
    }
    return vec4(0.0);
}

void main() {
    vec2 xy = vTexCoord - 0.5;
    xy *= vec2(u_aspectRatio, 1.);

    // vec2 xy = vTexCoord.xy;
    //sphereRotation =+ iTime;
    sphereRotation =+ u_rotation * TWO_PI;
    vec3 rayOrigin = vec3(0.0, 0.0, 0.0);
    vec3 rayDirection = normalize(vec3(xy, -focalLength));
    gl_FragColor = rayMarch(rayOrigin, rayDirection);
}
""", new Object[][]{{"radius", 1.0f},{"rotation", 0f},{"camDistance", 0.23f}}); }
    }

    public static class EdgeEffect extends Base {
        public EdgeEffect() { super("EdgeEffect", """
// Cubiqued - https://www.shadertoy.com/view/td2yDm
precision mediump float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;

uniform float u_amount;
uniform sampler2D u_texture;

varying vec2 vTexCoord;

void main()
{
    // I suggest playing around with this value
    float h = u_amount / 200.;
    
    vec4 o = texture2D(u_texture, vTexCoord);
    vec4 n = texture2D(u_texture, vTexCoord + vec2(0, h));
    vec4 e = texture2D(u_texture, vTexCoord + vec2(h, 0));
    vec4 s = texture2D(u_texture, vTexCoord - vec2(0, h));
    vec4 w = texture2D(u_texture, vTexCoord - vec2(h, 0));
    
    vec4 dy = (n - s) * 0.5;
    vec4 dx = (e - w) * 0.5;
    
    vec4 edge = sqrt(dx * dx + dy * dy);
    vec4 angle = atan(dy, dx);
   
    gl_FragColor = vec4(edge * 5.0); 
}
""", new Object[][]{{"amount", 1f}}); }
    }

    public static class CurveEffect extends Base {
        public CurveEffect() { super("CurveEffect", """
// Cubiqued, https://www.shadertoy.com/view/4ttXRH
precision highp float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;

uniform sampler2D u_texture;

varying vec2 vTexCoord;

#define PI acos(-1.)

uniform float u_innerRadius;
uniform float u_outerRadius;
uniform float u_aspectRatio;


void main()
{   
    vec2 uv = vTexCoord * 2.0 - 1.0;
    uv.x *= u_aspectRatio;
    uv.y *= -1.;
    
    float theta = atan( uv.y, uv.x );
    float dist = length( uv );
    
    //Make center circle and edge black
   	float a = smoothstep( u_innerRadius - 0.001, u_innerRadius + 0.001, dist );
    a *= 1.0 - smoothstep( u_outerRadius - 0.001, u_outerRadius + 0.001, dist );
    
    uv = vec2((theta + PI) / (PI * 2.0),
    		  (dist - u_innerRadius) / (u_outerRadius - u_innerRadius)
             );
   
	gl_FragColor = texture2D(u_texture , uv) * a;
}
""", new Object[][]{{"innerRadius", 0.2f},{"outerRadius", 0.8f}}); }
    }

    public static class GodraysEffect extends Base {
        public GodraysEffect() { super("GodraysEffect", """
// Godrays Effect
// Thanks to the Vizzy Team: vizzy.io 
precision mediump float;
precision mediump int;
precision lowp sampler2D;
precision lowp samplerCube;  
    
uniform sampler2D u_texture;

// uniform float u_time;
uniform float u_decay;
uniform float u_density;
uniform float u_weight;
uniform float u_rayCenterX;
uniform float u_rayCenterY;
uniform float u_rayOpacity;
uniform float u_saturation;

uniform float u_ignoreDark;
uniform float u_renderInputOnTop;

uniform float u_sampleCount;

#define ignoreDark floatToBool(u_ignoreDark)
#define renderInputOnTop floatToBool(u_renderInputOnTop)
#define nsamples floatToInt(u_sampleCount)

varying vec2 vTexCoord;

int floatToInt(float f) { return int(f); }

bool floatToBool(float f) { return f > 0.5; }


// Algorithm found in https://medium.com/community-play-3d/god-rays-whats-that-5a67f26aeac2 // https://www.shadertoy.com/view/ls2Xzd

// https://github.com/jamieowen/glsl-blend
float blendScreen(float base, float blend) {
    return 1.0-((1.0-base)*(1.0-blend));
}
    
vec4 blendScreen(vec4 base, vec4 blend) {
    return vec4(blendScreen(base.r,blend.r),blendScreen(base.g,blend.g),blendScreen(base.b,blend.b),blendScreen(base.a,blend.a));
}
    
vec4 blendScreen(vec4 base, vec4 blend, float opacity) {
    return (blendScreen(base, blend) * opacity + base * (1.0 - opacity));
}

vec3 blendScreen(vec3 base, vec3 blend) {
    return vec3(blendScreen(base.r,blend.r),blendScreen(base.g,blend.g),blendScreen(base.b,blend.b));
}
    
vec3 blendScreen(vec3 base, vec3 blend, float opacity) {
    return (blendScreen(base, blend) * opacity + base * (1.0 - opacity));
}
    
vec4 saturation(vec4 col, float adjustment)
{
    const vec3 W = vec3(0.2125, 0.7154, 0.0721);
    vec3 color = col.rgb;
    vec3 intensityRGB = vec3(dot(color, W));
    vec4 intensityRGBA = vec4(intensityRGB, col.a);
    return mix(intensityRGBA, col, adjustment);
}
    
vec4 crepuscular_rays(vec2 texCoords, vec2 pos) {
    //float u_decay = 0.92;
    //float u_density = 1.0;
    //float u_weight = 0.58767;
    /// NUM_SAMPLES will describe the rays quality, you can play with
    //const int nsamples =50;

    vec2 tc = vTexCoord;
    
    vec2 deltaTexCoord = tc - pos.xy;
    
    deltaTexCoord *= (1.0 / float(nsamples) * u_density);
    
    float illuminationDecay = 1.0;
  
    vec4 color = texture2D(u_texture, tc.xy);
  
    tc += deltaTexCoord * fract( sin(dot(texCoords.xy+fract(0.), vec2(12.9898, 78.233)))* 43758.5453 );
    
    for (int i = 0; i < nsamples; i++)
    {
        tc -= deltaTexCoord;
        vec4 sampl = texture2D(u_texture, tc.xy);

        sampl *= illuminationDecay * u_weight;
        
        if(!ignoreDark)
          color = blendScreen(color, sampl, u_rayOpacity);
        else {
          color = vec4(blendScreen(color.rgb, sampl.rgb, u_rayOpacity), color.a);
        }
        illuminationDecay *= u_decay;
    }

    color = saturation(color, u_saturation);

    if(renderInputOnTop) {
      color.rgb *= vec3(1.0 - texture2D(u_texture, vTexCoord).a);
      color.rgb += texture2D(u_texture, vTexCoord).rgb;
    }

    return color;
}

void main(){
  vec2 uv = vTexCoord;
  vec2 pos = vec2((u_rayCenterX * -1. + 0.5), (u_rayCenterY * -1. + 0.5));
  gl_FragColor = crepuscular_rays(uv, pos.xy);
}
""", new Object[][]{{"decay", 0.95f},{"density", 0.5f},{"weight", 0.5f},{"rayCenterX", 0f},{"rayCenterY", 0f},{"rayOpacity", 1f},{"saturation", 1f},{"ignoreDark", 0f},{"renderInputOnTop", 0f},{"sampleCount", 50f}}); }
    }

    public static class ZoomBlurEffect extends Base {
        public ZoomBlurEffect() { super("ZoomBlurEffect", """
precision mediump float;
// shader author(s): PixiJS + Cubiq
uniform float u_strength;
uniform float u_innerRadius;
uniform float u_radius;
uniform float u_passes;
uniform float u_gradientLength;
uniform float u_centerX;
uniform float u_centerY;
uniform float u_aspectRatio;



// uniform vec2 resolution;

// #define u_centerX 0.5
// #define u_centerY 0.5

#define resolution vec2(u_aspectRatio,1.)

varying vec2 vTexCoord;
uniform sampler2D u_texture;


float rand(vec2 co, float seed) {
  const float a = 12.9898, b = 78.233, c = 43758.5453;
  float dt = dot(co + seed, vec2(a, b));
  float sn = mod(dt, 3.14159);
  return fract(sin(sn) * c + seed);
}

void main()
{
  // Define your variables 
  vec2 iCenter = (vec2(u_centerX, u_centerY)+1.)/2.; // Example center position
  float iStrength = u_strength; // Example u_strength
  float iInnerRadius = u_innerRadius; // Example inner u_radius
//   float iRadius = 10000.; // Example u_radius
  float iRadius = u_radius/0.9; // Example 
  float iMaxKernelSize = u_passes*100.; // Example max kernel size

  //vec2 vTexCoord = gl_FragCoord / resolution.xy;
  // Convert uCenter, uu_InnerRadius, and uu_Radius to screen space
  iCenter *= resolution.xy;
  iInnerRadius *= min(resolution.x, resolution.y);
  iRadius *= min(resolution.x, resolution.y);
  

   
  float minGradient = iInnerRadius * 0.3 * u_gradientLength*5.;
  float u_innerRadius = (iInnerRadius + minGradient * 0.5) / resolution.x;

  float gradient = iRadius * 0.3;
  float u_radius = (iRadius - gradient * 0.5) / resolution.x;


  float countLimit = iMaxKernelSize;

  vec2 dir = vec2(iCenter.xy / resolution.xy - vTexCoord.xy);
  float dist = length(vec2(dir.x, dir.y * resolution.y / resolution.x));

  float u_strength = iStrength;

  float delta = 0.0;
  float gap;
  if (dist < u_innerRadius) {
      delta = u_innerRadius - dist;
      gap = minGradient;
  } else if (u_radius >= 0.0 && dist > u_radius) {
      delta = dist - u_radius;
      gap = gradient;
  }

  if (delta > 0.0) {
      float normalCount = gap / resolution.x;
      delta = (normalCount - delta) / normalCount;
      countLimit *= delta;
      u_strength *= delta;
      if (countLimit < 1.0)
      {
          gl_FragColor = texture2D(u_texture, vTexCoord.xy);
          return;
      }
  }

  // randomize the lookup values to hide the fixed number of samples
  float offset = rand(vTexCoord.xy, 0.0);

  float total = 0.0;
  vec4 color = vec4(0.0);

  dir *= u_strength;

  for (float t = 0.0; t < iMaxKernelSize; t++) {
      float percent = (t + offset) / iMaxKernelSize;
      float weight = 4.0 * (percent - percent * percent);
      vec2 p = vTexCoord.xy + dir * percent;
      vec4 mysample = texture2D(u_texture, p);

      // switch to pre-multiplied alpha to correctly blur transparent images
      // sample.rgb *= sample.a;

      color += mysample * weight;
      total += weight;

      if (t > countLimit){
          break;
      }
  }

  color /= total;
  // switch back from pre-multiplied alpha
  // color.rgb /= color.a + 0.00001;

  gl_FragColor = color;
}
""", new Object[][]{{"strength", 0.5f},{"innerRadius", 0f},{"radius", 1f},{"passes", 1f},{"gradientLength", 0.5f},{"centerX", 0f},{"centerY", 0f}}); }
    }

    public static class TwirlEffect extends Base {
        public TwirlEffect() { super("TwirlEffect", """
precision mediump float;
uniform sampler2D u_texture;
uniform float u_amount;
uniform float u_centerX;
uniform float u_centerY;
uniform float u_radius;
uniform float u_aspectRatio;

varying vec2 vTexCoord;

void main() {

     // Parameters for the effect
    float effectRadius = u_radius;
    float effectAngle = u_amount;

    vec2 u_center = vec2(u_centerX, u_centerY);

    vec2 center = (u_center + 1.0)/2.0;
    //center = (center == vec2(0.0, 0.0)) ? vec2(0.5, 0.5) : center;

    // vec2 iResolution = vec2(900.0, 1600.0);
    // Calculate the normalized UV coordinates
     vec2 uv = vTexCoord.xy - center;

    // Calculate the length of the UV vector
    float len = length(uv * vec2(u_aspectRatio, 1.));

    // Calculate the angle for the effect
    float angle = atan(uv.y, uv.x) + effectAngle * smoothstep(effectRadius, 0.0, len);

    // Calculate the radius from the center
    float radius = length(uv);
    
    vec2 newUV = vec2(radius * cos(angle), radius * sin(angle)) + center;

    // Sample the texture with the modified coordinates
    gl_FragColor = texture2D(u_texture, newUV);
}
""", new Object[][]{{"amount", 1f},{"centerX", 0f},{"centerY", 0f},{"radius", 0.5f}}); }
    }

    public static class Kaleidoscope extends Base {
        public Kaleidoscope() { super("Kaleidoscope", """
precision mediump float;
varying vec2 vTexCoord;
uniform sampler2D u_texture;
uniform float u_segments;
uniform float u_offset;

const float PI =3.14159265359;
const float TAU = 2.0 * PI;

void main() {
   if (u_segments == 0.0) {
      gl_FragColor = texture2D(u_texture, vTexCoord);
   } else { 
      vec2 centered = vTexCoord - 0.5;
      // to pol
      float r = length(centered);
      float theta = atan(centered.y, centered.x);
      theta = mod(theta, TAU / u_segments);
      theta = abs(theta - PI / u_segments);
      // back to cartesi
      vec2 newCoords = r * vec2(cos(theta), sin(theta)) + 0.5;
      gl_FragColor = texture2D(u_texture, mod(newCoords - u_offset, 1.0));
   }
}
""", new Object[][]{{"segments", 6f},{"offset", 0f}}); }
    }

}
