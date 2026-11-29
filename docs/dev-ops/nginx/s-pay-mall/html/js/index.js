// IDEA静态服务（如63342）没有/api反向代理，商城请求改发8080；Nginx 80/443则沿用同源/api。
const MALL_API_BASE = ['', '80', '443'].includes(window.location.port) ? '' : 'http://127.0.0.1:8080'
// 页面由商城入口托管；营销查询直连本机拼团服务，支付始终走商城接口。
const MARKET_URL = 'http://127.0.0.1:8091'
const GOODS_ID = '9890001'
let marketConfig = null
let pendingForm = null
let pendingMock = null
let submitting = false
let countdownTimer = null

// loginToken 在当前学习工程中保存 openid，不是经过服务端验证的会话令牌。
document.addEventListener('DOMContentLoaded', async () => {
    const cookie = document.cookie.split('; ').find(item => item.startsWith('loginToken='))
    const userId = cookie ? decodeURIComponent(cookie.slice('loginToken='.length)) : ''
    if (!userId) {
        window.location.href = 'login.html'
        return
    }
    document.getElementById('accountInfo').textContent = `当前用户：${userId}`
    document.querySelector('.buy-alone').addEventListener('click', () => createPayOrder(userId, 0))
    document.querySelector('.group-buy').addEventListener('click', () => createPayOrder(userId, 1))
    const modal = document.getElementById('paymentModal')
    document.getElementById('cancelPayment').addEventListener('click', () => modal.close())
    modal.addEventListener('close', () => { pendingForm = null; pendingMock = null })
    document.getElementById('completePayment').addEventListener('click', async () => {
        if (pendingMock) {
            await confirmMockPayment()
            return
        }
        if (!pendingForm) return
        document.getElementById('completePayment').disabled = true
        // 不执行HTML中的脚本，也不按document.forms[0]误提交页面里的其他表单。
        document.body.appendChild(pendingForm)
        HTMLFormElement.prototype.submit.call(pendingForm)
    })
    try {
        const response = await fetch(`${MARKET_URL}/api/v1/gbm/index/query_group_buy_market_config`, {
            method: 'POST', headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({userId, source: 's01', channel: 'c01', goodsId: GOODS_ID})
        })
        if (!response.ok) throw new Error(`首页请求失败（HTTP ${response.status}）`)
        const result = await response.json()
        if (result.code !== '0000') throw new Error(result.info || result.code)
        const data = result.data
        if (!data || !data.goods || data.goods.goodsId !== GOODS_ID
                || !data.activityId || !Array.isArray(data.teamList) || !data.teamStatistic
                || [data.goods.originalPrice, data.goods.payPrice, data.goods.deductionPrice]
                    .some(price => price == null || !Number.isFinite(Number(price)) || Number(price) < 0)) {
            throw new Error('首页响应缺少活动ID或有效商品信息，请先完成本节后端增量')
        }
        marketConfig = data
        renderMarketConfig(userId)
    } catch (error) {
        showPageError(error.message || '首页查询失败，请检查拼团服务')
    }
})

/** 展示试算价格与团快照；锁满不能再参团，但锁满不等于全部支付成功。 */
function renderMarketConfig(userId) {
    const {goods, teamList, teamStatistic} = marketConfig
    document.getElementById('groupPrice').textContent = `¥${Number(goods.payPrice).toFixed(2)}`
    document.getElementById('originalPrice').textContent = `¥${Number(goods.originalPrice).toFixed(2)}`
    document.getElementById('promotionText').textContent =
        `直降 ¥${Number(goods.deductionPrice).toFixed(2)} · ${teamStatistic.allTeamCount} 个团 / ${teamStatistic.allTeamCompleteCount} 个已成团 / ${teamStatistic.allTeamUserCount} 人参与`
    document.querySelector('.buy-alone').textContent = `单独购买 ¥${Number(goods.originalPrice).toFixed(2)}`
    document.querySelector('.group-buy').textContent = `开团购买 ¥${Number(goods.payPrice).toFixed(2)}`
    const list = document.querySelector('.group-list')
    list.replaceChildren()
    if (teamList.length === 0) list.textContent = '暂时没有进行中的团，来发起第一个吧。'
    teamList.forEach(team => {
        const item = document.createElement('div')
        item.className = 'group-item'
        const info = document.createElement('div')
        const name = document.createElement('p')
        name.className = 'user-info'
        name.textContent = `${team.userId} 的团`
        const status = document.createElement('p')
        status.className = 'group-status'
        status.textContent = `已支付 ${team.completeCount}/${team.targetCount} 人 · 剩余名额 ${Math.max(0, team.targetCount - team.lockCount)}`
        const countdown = document.createElement('span')
        countdown.className = 'countdown'
        countdown.dataset.endTime = new Date(team.validEndTime).getTime()
        const button = document.createElement('button')
        button.className = 'group-btn'
        button.dataset.full = String(team.lockCount >= team.targetCount)
        button.dataset.endTime = countdown.dataset.endTime
        button.textContent = '参与拼团'
        // 首页没有商城支付状态，不能仅凭相同userId断言有待支付单；旧单复用由商城判断。
        button.addEventListener('click', () => createPayOrder(userId, 1, team.teamId))
        info.append(name, status, countdown)
        item.append(info, button)
        list.appendChild(item)
    })
    updatePurchaseButtons()
    countdownTimer = setInterval(updatePurchaseButtons, 1000)
}

function updatePurchaseButtons() {
    document.querySelectorAll('.buy-alone, .group-buy').forEach(button => {
        button.disabled = submitting || !marketConfig
    })
    document.querySelectorAll('.group-btn').forEach(button => {
        const expired = !Number.isFinite(Number(button.dataset.endTime)) || Number(button.dataset.endTime) <= Date.now()
        const full = button.dataset.full === 'true'
        button.disabled = submitting || full || expired
        if (expired) button.textContent = '已结束'
        else if (full) button.textContent = '名额已锁满'
    })
    document.querySelectorAll('.countdown').forEach(element => {
        let seconds = Math.max(0, Math.floor((Number(element.dataset.endTime) - Date.now()) / 1000))
        if (!Number.isFinite(seconds)) seconds = 0
        element.textContent = [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
            .map(value => String(value).padStart(2, '0')).join(':')
    })
}

/** 只发下单意图，不传金额、外部单号或通知地址；这些事实归商城服务端负责。 */
async function createPayOrder(userId, marketType, teamId = null) {
    if (submitting || !marketConfig || document.getElementById('paymentModal').open) return
    submitting = true
    pendingForm = null
    pendingMock = null
    document.getElementById('pageError').hidden = true
    updatePurchaseButtons()
    const request = {userId, productId: marketConfig.goods.goodsId, marketType}
    if (marketType === 1) Object.assign(request, {activityId: marketConfig.activityId, teamId})
    try {
        const response = await fetch(`${MALL_API_BASE}/api/v1/alipay/create_pay_order`, {
            method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(request)
        })
        if (!response.ok) throw new Error(`下单失败（HTTP ${response.status}）`)
        const result = await response.json()
        if (result.code !== '0000') throw new Error(result.info || result.code)
        if (typeof result.data === 'string' && result.data.trim().startsWith('{')) {
            const payment = JSON.parse(result.data)
            if (payment.paymentMode !== 'MOCK' || !/^\d{12}$/.test(payment.orderId)
                    || typeof payment.token !== 'string' || !payment.token
                    || !Number.isFinite(Number(payment.payAmount)) || Number(payment.payAmount) <= 0) {
                throw new Error('模拟支付描述异常')
            }
            pendingMock = {orderId: payment.orderId, token: payment.token}
            document.getElementById('paymentTitle').textContent = '本地模拟支付（不扣款）'
            document.getElementById('paymentAmount').textContent = `模拟金额：¥${Number(payment.payAmount).toFixed(2)}`
            document.getElementById('outTradeNo').textContent = `商城订单：${payment.orderId}`
            document.getElementById('paymentNotice').textContent = '仅在本机确认模拟付款，不经过支付宝或验签。取消不会撤单或释放团名额。'
            document.getElementById('completePayment').textContent = '确认模拟支付'
        } else {
            preparePaymentForm(result.data)
            document.getElementById('paymentTitle').textContent = '确认沙箱支付'
            document.getElementById('paymentNotice').textContent = '金额来自商城支付表单，确认后跳转支付宝沙箱。取消不会撤单或释放团名额。'
            document.getElementById('completePayment').textContent = '前往沙箱'
        }
        document.getElementById('completePayment').disabled = false
        document.getElementById('paymentModal').showModal()
    } catch (error) {
        showPageError(error.message || '下单失败，请检查商城服务')
    } finally {
        submitting = false
        updatePurchaseButtons()
    }
}

/** 模拟确认只提交凭据；金额和支付时间由服务端确定，不调用真实支付宝回调。 */
async function confirmMockPayment() {
    const payment = pendingMock
    if (!payment || submitting) return
    submitting = true
    const confirm = document.getElementById('completePayment')
    const cancel = document.getElementById('cancelPayment')
    confirm.disabled = true
    cancel.disabled = true
    try {
        const response = await fetch(`${MALL_API_BASE}/api/v1/mock/payment/confirm`, {
            method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(payment)
        })
        if (!response.ok) throw new Error(`模拟确认失败（HTTP ${response.status}）`)
        const result = await response.json()
        if (result.code !== '0000') throw new Error(result.info || result.code)
        alert('模拟支付确认完成，不代表真实扣款；是否成团请核对订单记录。')
        window.location.reload()
    } catch (error) {
        pendingMock = null
        document.getElementById('paymentModal').close()
        showPageError(error.message || '模拟确认失败，请检查日志及双库状态，不连续重试')
    } finally {
        submitting = false
        cancel.disabled = false
        updatePurchaseButtons()
    }
}

/** 仅接收支付宝沙箱POST表单及隐藏字段；解析出的金额用于展示，不修改签名内容。 */
function preparePaymentForm(html) {
    if (typeof html !== 'string') throw new Error('商城没有返回支付表单')
    const parsed = new DOMParser().parseFromString(html, 'text/html')
    const forms = parsed.querySelectorAll('form')
    if (forms.length !== 1) throw new Error('支付表单数量异常')
    const source = forms[0]
    const action = new URL(source.getAttribute('action'))
    if (action.origin !== 'https://openapi-sandbox.dl.alipaydev.com'
            || action.pathname !== '/gateway.do' || source.method.toLowerCase() !== 'post') {
        throw new Error('支付表单不是允许的支付宝沙箱地址')
    }
    const inputs = [...source.querySelectorAll('input')]
    if (inputs.some(input => !['hidden', 'submit'].includes(input.type) || (input.type === 'hidden' && !input.name))) {
        throw new Error('支付字段格式异常')
    }
    // 支付宝表单可能附带一个submit控件；业务字段仍只取隐藏签名参数。
    const fields = inputs.filter(input => input.type === 'hidden')
    const bizInputs = fields.filter(input => input.name === 'biz_content')
    if (bizInputs.length !== 1) throw new Error('缺少唯一支付业务数据')
    const biz = JSON.parse(bizInputs[0].value)
    if (!/^\d{12}$/.test(String(biz.out_trade_no)) || !/^\d+(\.\d{1,2})?$/.test(String(biz.total_amount))
            || !Number.isFinite(Number(biz.total_amount)) || Number(biz.total_amount) <= 0) {
        throw new Error('支付订单号或金额异常')
    }
    const form = document.createElement('form')
    form.method = 'post'
    form.action = action.href
    form.acceptCharset = 'UTF-8'
    form.hidden = true
    // 重新创建隐藏输入，只复制name/value，不携带响应内的脚本、按钮或formaction覆盖。
    fields.forEach(input => {
        const field = document.createElement('input')
        field.type = 'hidden'
        field.name = input.name
        field.value = input.value
        form.appendChild(field)
    })
    pendingForm = form
    document.getElementById('paymentAmount').textContent = `支付金额：¥${Number(biz.total_amount).toFixed(2)}`
    document.getElementById('outTradeNo').textContent = `商城订单：${biz.out_trade_no}`
}

function showPageError(message) {
    const error = document.getElementById('pageError')
    error.textContent = message
    error.hidden = false
}

window.addEventListener('pagehide', () => clearInterval(countdownTimer))
