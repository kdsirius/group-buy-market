// IDEA静态服务（如63342）没有/api反向代理，自动改请求商城8080；Nginx 80/443则沿用同源/api。
const MALL_API_BASE = ['', '80', '443'].includes(window.location.port) ? '' : 'http://127.0.0.1:8080'

// 微信负责确认扫码；浏览器只轮询商城，拿到openid后用于本地学习下单。
document.addEventListener('DOMContentLoaded', () => {
    const status = document.getElementById('status')
    const retry = document.getElementById('retryLogin')
    const image = document.getElementById('qr-code-img')
    let timer = null
    let stopped = false
    let sceneStr = ''

    async function startLogin() {
        stopped = false
        clearTimeout(timer)
        retry.hidden = true
        retry.disabled = true
        image.hidden = true
        status.textContent = '正在获取浏览器指纹…'
        try {
            // 指纹只做场景关联，不是用户身份；本地库不发送使用统计。
            if (!sceneStr) {
                if (!window.FingerprintJS) throw new Error('浏览器指纹库未加载，请检查本地脚本')
                const agent = await window.FingerprintJS.load({monitoring: false})
                const fingerprint = await agent.get()
                if (!/^[a-f0-9]{32}$/i.test(fingerprint.visitorId)) throw new Error('浏览器指纹生成失败')
                sceneStr = fingerprint.visitorId.toUpperCase()
            }
            if (stopped) return
            status.textContent = '正在获取二维码…'
            const response = await fetch(`${MALL_API_BASE}/api/v1/login/weixin_qrcode_ticket_scene?sceneStr=${encodeURIComponent(sceneStr)}`)
            if (!response.ok) throw new Error(`获取二维码失败（HTTP ${response.status}）`)
            const result = await response.json()
            if (result.code !== '0000' || !result.data) throw new Error(result.info || '未取得二维码ticket')
            if (stopped) return
            image.src = 'https://mp.weixin.qq.com/cgi-bin/showqrcode?ticket=' + encodeURIComponent(result.data)
            image.hidden = false
            status.textContent = '二维码已就绪，等待扫码…'
            // 串行轮询：上次响应结束才安排下一次，避免慢请求重叠、旧码响应覆盖新码。
            const deadline = Date.now() + 60000
            timer = setTimeout(() => checkLogin(result.data, deadline), 3000)
        } catch (error) {
            fail(error.message || '获取二维码失败，请检查商城服务')
        }
    }

    async function checkLogin(ticket, deadline) {
        if (stopped) return
        if (Date.now() >= deadline) {
            fail('二维码已过期，请重新获取后扫码')
            return
        }
        try {
            const response = await fetch(`${MALL_API_BASE}/api/v1/login/check_login_scene?ticket=${encodeURIComponent(ticket)}&sceneStr=${encodeURIComponent(sceneStr)}`)
            if (!response.ok) throw new Error(`登录查询失败（HTTP ${response.status}）`)
            const result = await response.json()
            if (stopped) return
            if (result.code === '0000' && typeof result.data === 'string' && result.data.trim()) {
                stopped = true
                // 名称沿用loginToken，内容实际是openid，不可当作服务端认证凭证。
                document.cookie = `loginToken=${encodeURIComponent(result.data)}; Max-Age=2592000; Path=/; SameSite=Lax`
                status.textContent = '扫码成功，正在进入商城…'
                window.location.href = 'index.html'
                return
            }
            if (result.code !== '0003') throw new Error(result.info || '登录查询返回异常')
            timer = setTimeout(() => checkLogin(ticket, deadline), 3000)
        } catch (error) {
            fail(error.message || '登录查询失败，请重试')
        }
    }

    function fail(message) {
        clearTimeout(timer)
        status.textContent = message
        retry.hidden = false
        retry.disabled = false
        image.hidden = true
    }

    retry.addEventListener('click', startLogin)
    window.addEventListener('pagehide', () => { stopped = true; clearTimeout(timer) })
    startLogin()
})
