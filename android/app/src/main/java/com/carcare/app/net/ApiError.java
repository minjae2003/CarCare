package com.carcare.app.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * 서버 오류 응답에서 사용자에게 보여줄 문장을 꺼낸다.
 *  - 우리 API의 오류:      { "message": "이미 사용 중인 이메일입니다." }
 *  - 입력값 검사 오류(400): { "errors": { "Password": ["비밀번호는 ..."] } }
 */
public final class ApiError {

    private ApiError() { }

    public static String message(Response<?> response) {
        try (ResponseBody body = response.errorBody()) {
            if (body != null) {
                String text = body.string();
                if (!text.isEmpty()) {
                    JsonObject json = JsonParser.parseString(text).getAsJsonObject();

                    if (json.has("message") && !json.get("message").isJsonNull()) {
                        return json.get("message").getAsString();
                    }

                    if (json.has("errors") && json.get("errors").isJsonObject()) {
                        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("errors").entrySet()) {
                            JsonArray list = e.getValue().getAsJsonArray();
                            if (list.size() > 0) return list.get(0).getAsString();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // JSON이 아니면 아래 기본 문장
        }

        switch (response.code()) {
            case 401: return "로그인이 필요합니다.";
            case 403: return "권한이 없습니다.";
            case 404: return "찾을 수 없습니다.";
            default:  return "오류가 발생했습니다. (코드 " + response.code() + ")";
        }
    }

    /** 서버에 아예 연결하지 못했을 때 (서버가 꺼져 있거나 주소가 틀림) */
    public static String connectionFailed() {
        return "서버에 연결할 수 없습니다. 서버가 켜져 있는지 확인해 주세요.";
    }
}
