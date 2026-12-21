package com.expensetracker.security;

import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.Map;

/**
 * Applies the same rule to JSON bodies. A body {@code userId} that is someone else's is refused;
 * a missing one is filled in with the signed-in user, so services always see the real owner.
 */
@RestControllerAdvice
public class UserScopeBodyAdvice extends RequestBodyAdviceAdapter {

    private static final String FIELD = "userId";

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (body == null || isAdminRequest()) {
            return body;
        }
        String current = UserScope.currentUserId();
        if (body instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked")
            Map<Object, Object> map = (Map<Object, Object>) raw;
            Object sent = map.get(FIELD);
            if (sent != null) {
                UserScope.check(sent.toString());
            } else if (current != null) {
                try {
                    map.put(FIELD, current);
                } catch (UnsupportedOperationException ignored) {
                    // An immutable map without a userId: nothing to check or fill
                }
            }
            return body;
        }
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(body);
        if (bean.isReadableProperty(FIELD)) {
            Object sent = bean.getPropertyValue(FIELD);
            if (sent != null) {
                UserScope.check(sent.toString());
            } else if (current != null && bean.isWritableProperty(FIELD)
                    && String.class.equals(bean.getPropertyType(FIELD))) {
                bean.setPropertyValue(FIELD, current);
            }
        }
        return body;
    }

    private static boolean isAdminRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return UserScope.isAdminPath(attrs.getRequest().getRequestURI());
        }
        return false;
    }
}
