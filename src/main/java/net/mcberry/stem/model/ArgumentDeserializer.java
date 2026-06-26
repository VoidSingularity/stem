/**
 * MIT License
 * <p>
 * Copyright (c) 2026 VoidSingularity
 * <p>
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * <p>
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * <p>
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package net.mcberry.stem.model;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class ArgumentDeserializer implements JsonDeserializer<MinecraftVersionInfo.Argument> {

    @Override
    public MinecraftVersionInfo.Argument deserialize(JsonElement json, Type typeOfT,
                                                     JsonDeserializationContext context) {
        MinecraftVersionInfo.Argument arg = new MinecraftVersionInfo.Argument();

        if (json.isJsonPrimitive()) {
            arg.value = json.getAsString();
            return arg;
        }

        if (!json.isJsonObject()) {
            return arg;
        }

        JsonObject obj = json.getAsJsonObject();

        if (obj.has("rules")) {
            arg.rules = context.deserialize(obj.get("rules"),
                    new TypeToken<List<MinecraftVersionInfo.Rule>>() {
                    }.getType());
        }

        if (obj.has("value")) {
            JsonElement val = obj.get("value");
            if (val.isJsonPrimitive()) {
                arg.value = val.getAsString();
            } else if (val.isJsonArray()) {
                List<String> list = new ArrayList<>();
                for (JsonElement e : val.getAsJsonArray()) {
                    list.add(e.getAsString());
                }
                arg.value = list;
            }
        }

        if (obj.has("values")) {
            arg.values = context.deserialize(obj.get("values"),
                    new TypeToken<List<String>>() {
                    }.getType());
        }

        return arg;
    }
}