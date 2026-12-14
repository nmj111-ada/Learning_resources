package com.itheima.service.service.impl;

import com.itheima.service.mapper.CustomerBusinessMapper;
import com.itheima.service.mapper.CustomerBusinessMapper.PlanLink;
import com.itheima.service.mapper.InsurancePlanMapper;
import com.itheima.service.pojo.CustomerBusiness.OrderInput;
import com.itheima.service.pojo.CustomerBusiness.Claim;
import com.itheima.service.pojo.CustomerBusiness.Order;
import com.itheima.service.pojo.CustomerBusiness.Policy;
import com.itheima.service.service.CustomerBusinessService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class CustomerBusinessServiceImpl implements CustomerBusinessService {
    private static final String DEMO_ORDER_PREFIX = "demo-quote:";
    private final CustomerBusinessMapper mapper;

    private final InsurancePlanMapper plans;

    public CustomerBusinessServiceImpl(CustomerBusinessMapper mapper, InsurancePlanMapper plans) {
        this.mapper = mapper;
        this.plans = plans;
    }

    /** 每份模拟报价只生成一笔订单。金额和商品都从数据库读取，并发重试由唯一键合并。 */
    @Override
    @Transactional
    public Order createOrder(long userId, OrderInput input) {
        UUID quoteId = input.quoteId();
        if (quoteId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先进行保费试算");
        }
        String key = DEMO_ORDER_PREFIX + quoteId;
        if ((input.planId() == null) != (input.itemId() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "方案和方案项必须同时提供");
        }
        mapper.insertOrder(userId, UUID.randomUUID(), quoteId, key, input.planId(), input.itemId());
        Order order = mapper.findOrders(userId, null, key).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "报价或方案项不可用，请重新试算并检查方案"));
        if (!new PlanLink(input.planId(), input.itemId()).equals(mapper.findPlanLink(userId, order.id()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该报价已用于另一笔订单，请重新试算");
        }
        return order;
    }

    /** 按当前用户查询订单列表。 */
    @Override
    public List<Order> listOrders(long userId) {
        return mapper.findOrders(userId, null, null);
    }

    /** 按当前用户和订单 ID 查询详情。 */
    @Override
    public Order getOrder(long userId, UUID id) {
        return mapper.findOrders(userId, id, null).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到订单"));
    }

    /** 把待支付订单改为已取消，重复取消返回同一笔订单。 */
    @Override
    @Transactional
    public Order cancelOrder(long userId, UUID id) {
        mapper.updatePendingOrder(userId, id, "cancelled", null);
        Order order = getOrder(userId, id);
        if (!"cancelled".equals(order.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前订单无法取消");
        }
        return order;
    }

    /** 同一个事务完成状态变更和签发保单。条件更新只允许其中一次请求签发，重试读取原保单。 */
    @Override
    @Transactional
    public Policy payOrder(long userId, UUID id) {
        if (mapper.updatePendingOrder(userId, id, "completed", DEMO_ORDER_PREFIX) == 1) {
            if (mapper.insertDemoPolicy(userId, id) != 1) {
                throw new IllegalStateException("模拟订单缺少报价，无法出单");
            }
            PlanLink link = mapper.findPlanLink(userId, id);
            if (link != null && link.planId() != null) {
                // 锁住方案后再更新方案项。不同订单同时支付同一方案项时，只允许一次成功。
                plans.lockOwnedPlan(userId, link.planId()).orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "方案已不可用"));
                if (plans.markInsured(link.planId(), link.itemId()) != 1) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "方案项已投保或已不可用");
                }
                plans.refreshStatus(link.planId());
            }
            return getPolicy(userId, id);
        }
        Order order = getOrder(userId, id);
        if ("completed".equals(order.status())) {
            return getPolicy(userId, id);
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "当前订单无法模拟支付");
    }

    /** 按当前用户查询保单列表。 */
    @Override
    public List<Policy> listPolicies(long userId) {
        return mapper.findPolicies(userId, null);
    }

    /** 按当前用户和保单 ID 查询详情。 */
    @Override
    public Policy getPolicy(long userId, UUID id) {
        return mapper.findPolicies(userId, id).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到保单"));
    }

    /** 按当前用户查询已有理赔记录。 */
    @Override
    public List<Claim> listClaims(long userId) {
        return mapper.findClaims(userId, null);
    }

    /** 按当前用户和理赔 ID 查询案件详情。 */
    @Override
    public Claim getClaim(long userId, UUID id) {
        return mapper.findClaims(userId, id).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到理赔记录"));
    }
}
