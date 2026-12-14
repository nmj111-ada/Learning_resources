package com.itheima.service.service;

import com.itheima.service.pojo.InsurancePlan;
import java.util.List;
import java.util.UUID;

public interface InsurancePlanService {
    /** 保存当前用户选中的商品为保险方案。 */
    InsurancePlan savePlan(long userId, InsurancePlan.Input input);

    /** 查询当前用户的保险方案，并返回每个方案项的状态。 */
    List<InsurancePlan> listPlans(long userId);

    /** 查询一个属于当前用户的保险方案。 */
    InsurancePlan getPlan(long userId, UUID planId);
}
