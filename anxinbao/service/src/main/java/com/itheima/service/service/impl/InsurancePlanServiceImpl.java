package com.itheima.service.service.impl;

import com.itheima.service.mapper.InsurancePlanMapper;
import com.itheima.service.pojo.InsurancePlan;
import com.itheima.service.service.InsurancePlanService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class InsurancePlanServiceImpl implements InsurancePlanService {
    private final InsurancePlanMapper mapper;

    public InsurancePlanServiceImpl(InsurancePlanMapper mapper) {
        this.mapper = mapper;
    }

    /** 按选择顺序保存商品。一项无效时回滚整个方案。 */
    @Override
    @Transactional
    public InsurancePlan savePlan(long userId, InsurancePlan.Input input) {
        String name = input.name() == null ? "" : input.name().strip();
        List<Long> products = input.productIds();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 120 || products == null || products.isEmpty()
                || products.size() > 30 || products.contains(null) || products.stream().distinct().count() != products.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写方案名称并选择 1 至 30 款不同商品");
        }
        UUID id = UUID.randomUUID();
        mapper.insertPlan(userId, id, name);
        for (int index = 0; index < products.size(); index++) {
            if (mapper.insertActiveItem(id, products.get(index), index + 1) != 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "方案中有商品已下架或不存在");
            }
        }
        return getPlan(userId, id);
    }

    /** 返回当前用户的方案列表和方案项，用同一个数据库快照读取父子记录。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<InsurancePlan> listPlans(long userId) {
        return mapper.findOwnedPlans(userId, null).stream().map(this::withItems).toList();
    }

    /** 按登录用户和方案 ID 查询详情。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InsurancePlan getPlan(long userId, UUID planId) {
        return mapper.findOwnedPlans(userId, planId).stream().findFirst().map(this::withItems)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到保险方案"));
    }

    /** 补齐方案项，供详情和顾问卡片共用。 */
    private InsurancePlan withItems(InsurancePlan plan) {
        return new InsurancePlan(plan.id(), plan.planName(), plan.summary(), plan.status(),
                plan.annualPremiumBudget(), mapper.findItems(plan.id()));
    }
}
