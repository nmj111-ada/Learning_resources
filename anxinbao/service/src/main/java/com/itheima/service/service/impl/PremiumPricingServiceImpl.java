package com.itheima.service.service.impl;

import com.itheima.service.mapper.PremiumPricingMapper;
import com.itheima.service.mapper.PremiumPricingMapper.PricingConfig;
import com.itheima.service.pojo.PremiumPricing.Quote;
import com.itheima.service.pojo.PremiumPricing.QuoteInput;
import com.itheima.service.pojo.PremiumPricing.Template;
import com.itheima.service.service.PremiumPricingService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
public class PremiumPricingServiceImpl implements PremiumPricingService {
    private final PremiumPricingMapper mapper;

    public PremiumPricingServiceImpl(PremiumPricingMapper mapper) {
        this.mapper = mapper;
    }

    /** 只公开表单定义和版本号，内部费率由后端读取。 */
    @Override
    public Template getTemplate(long productId) {
        PricingConfig config = activeConfig(productId);
        return new Template(config.schemaVersion(), config.schema());
    }

    /** 使用数据库配置计算模拟报价，并记录所使用的模板版本。 */
    @Override
    public Quote createMockQuote(long productId, Long userId, QuoteInput input) {
        PricingConfig config = activeConfig(productId);
        if (!config.schemaVersion().equals(input.schemaVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "试算模板已更新，请重新加载表单");
        }
        validateAnswers(config.schema(), input.answers());
        BigDecimal total = calculate(config.mockConfig(), input.answers());
        Quote quote = new Quote(UUID.randomUUID(), total, "mock_adapter",
                OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(30), "CNY");
        mapper.insertQuote(productId, userId, config, input.answers(), quote);
        return quote;
    }

    /** 找到与商品绑定的有效演示配置。 */
    private PricingConfig activeConfig(long productId) {
        return mapper.findActiveConfig(productId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "该商品暂未开放保费试算"));
    }

    /** 检查必填、数值范围和选项。表单的点分字段名在请求里按原样作为键。 */
    private static void validateAnswers(JsonNode schema, JsonNode answers) {
        if (answers == null || !answers.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写试算参数");
        }
        int answered = 0;
        for (JsonNode field : schema.path("fields")) {
            JsonNode answer = answers.path(field.path("key").asText());
            if (answer.isMissingNode() && !field.path("required").asBoolean()) {
                continue;
            }
            if (answer.isMissingNode() || !validAnswer(schema, field, answer)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "请检查" + field.path("label").asText());
            }
            answered++;
        }
        if (answered != answers.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "包含模板之外的试算参数");
        }
    }

    /** 允许模板内联选项，也允许计划字段引用模板顶部的选项列表。 */
    private static boolean validAnswer(JsonNode schema, JsonNode field, JsonNode answer) {
        if ("integer".equals(field.path("type").asText())) {
            return answer.isIntegralNumber() && answer.canConvertToInt()
                    && answer.asInt() >= field.path("min").asInt(Integer.MIN_VALUE)
                    && answer.asInt() <= field.path("max").asInt(Integer.MAX_VALUE);
        }
        JsonNode options = field.has("options_ref")
                ? schema.path(field.path("options_ref").asText()) : field.path("options");
        for (JsonNode option : options) {
            JsonNode value = option.isObject() ? option.path("value") : option;
            if (value.equals(answer) || (value.isNumber() && answer.isNumber()
                    && value.decimalValue().compareTo(answer.decimalValue()) == 0)) {
                return true;
            }
        }
        return false;
    }

    /** 按计划基价乘以年龄和各项系数，最终统一保留到分。 */
    private static BigDecimal calculate(JsonNode config, JsonNode answers) {
        BigDecimal premium = config.path("base_premium_by_plan").path(answers.path("plan_code").asText()).decimalValue();
        int age = answers.path("insured.age").asInt();
        for (JsonNode band : config.path("age_factor")) {
            if (age >= band.path("min").asInt() && age <= band.path("max").asInt()) {
                premium = premium.multiply(band.path("factor").decimalValue());
                break;
            }
        }
        premium = premium.multiply(factor(config, "gender_factor", answers.path("insured.gender")));
        premium = premium.multiply(factor(config, "occupation_factor", answers.path("insured.occupation_class")));
        premium = premium.multiply(factor(config, "social_security_factor", answers.path("insured.social_security")));
        premium = premium.multiply(factor(config, "deductible_factor", answers.path("coverage.deductible")));
        if (config.path("coverage_factor_enabled").asBoolean()) {
            premium = premium.multiply(answers.path("coverage.coverage_amount").decimalValue())
                    .divide(config.path("coverage_unit").decimalValue(), MathContext.DECIMAL128);
        }
        return premium.setScale(2, RoundingMode.HALF_UP);
    }

    /** 商品未配置某项费率时，该项不影响保费。 */
    private static BigDecimal factor(JsonNode config, String key, JsonNode answer) {
        String value = answer.isNumber() ? answer.decimalValue().stripTrailingZeros().toPlainString() : answer.asText();
        JsonNode multiplier = config.path(key).path(value);
        return multiplier.isNumber() ? multiplier.decimalValue() : BigDecimal.ONE;
    }
}
