package com.itheima.service.service;

import com.itheima.service.pojo.PremiumPricing.Quote;
import com.itheima.service.pojo.PremiumPricing.QuoteInput;
import com.itheima.service.pojo.PremiumPricing.Template;

public interface PremiumPricingService {
    /** 查询商品当前启用的试算模板，供前端生成输入表单。 */
    Template getTemplate(long productId);

    /** 校验表单答案，计算演示保费并保存报价。有登录会话时将报价关联到当前用户。 */
    Quote createMockQuote(long productId, Long userId, QuoteInput input);
}
