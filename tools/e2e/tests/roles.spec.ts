import {test,expect,type Page} from 'playwright/test'
const mobile='http://127.0.0.1:15174'
const admin='http://127.0.0.1:15173'
async function login(page:Page,account:string,base:string) {
  await page.setViewportSize(base===mobile?{width:390,height:844}:{width:1366,height:768})
  await page.goto(base+'/login')
  await page.getByPlaceholder(/请输入.*账号/).fill(account)
  await page.getByPlaceholder('请输入密码').fill('Yilin@2026')
  await page.locator('button[type=submit]').click()
  await expect(page).not.toHaveURL(/login/, {timeout: 30000})
}
for (const [user,port] of [['elder01','elder'],['family01','family'],['worker01','worker']]) {
  test('@mobile @smoke '+port+' 登录与首页',async({page})=>{
    const failures:string[]=[]
    page.on('response',r=>{if(r.status()>=400 && r.url().includes('/api/'))failures.push(new URL(r.url()).pathname)})
    await login(page,user,mobile)
    await expect(page.locator('html')).toHaveAttribute('data-port',port)
    await expect(page.getByText(port==='worker'?'我的服务安排':port==='elder'?'上门助洁':'家人照护总览',{exact:true}).first()).toBeVisible()
    if(port==='elder'){
      await page.getByRole('button',{name:'上门助洁',exact:true}).first().click()
      await expect(page.getByText('居家适老保洁护理').first()).toBeVisible()
    }
    if(port==='family')await expect(page.getByText('周长青',{exact:false}).first()).toBeVisible()
    if(port==='worker')await expect(page.getByText(/等待接单/).first()).toBeVisible()
    expect(failures).toEqual([])
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
  })
}
for(const account of ['admin','staff01']) {
  test('@smoke '+account+' 运营看板及排班测算',async({page})=>{
    await login(page,account,admin)
    await page.goto(admin+'/dashboard')
    await expect(page.getByText('今日履约与待办')).toBeVisible()
    const audit = page.waitForResponse(r=>r.url().includes('/privacy/audit?'))
    await page.getByRole('button',{name:'敏感访问记录'}).first().click()
    expect((await audit).ok()).toBeTruthy()
    await expect(page.getByRole('dialog').getByText('暂无访问记录')).toBeVisible()
    await page.keyboard.press('Escape')
    await page.locator('.operations summary').click()
    await expect(page.locator('.operations details p')).toBeVisible()
    await page.locator('.operations button').filter({hasText:'待派单'}).first().click()
    await expect(page).toHaveURL(/orderStatus=PENDING_DISPATCH/)
  })
}
test('@mobile 求助登记与刷新回查',async({page})=>{
  await login(page,'elder01',mobile)
  await page.goto(mobile+'/emergency')
  await page.locator('#emg-location').fill('虚拟测试地址')
  await page.locator('#emg-desc').fill('自动化演练，请勿真实出动')
  await page.getByRole('button',{name:'发送求助',exact:true}).click()
  await page.locator('.van-dialog__confirm').click()
  await expect(page.locator('.receipt-title')).toContainText('等待受理')
  const id=await page.getByText(/^EM[0-9]+$/).innerText()
  await page.reload()
  await page.locator('.van-cell').filter({hasText:'等待受理'}).first().click()
  await expect(page.getByText(id,{exact:true})).toBeVisible()
})

test('@mobile 四类预约切换不串用服务需求',async({page})=>{
  await login(page,'elder01',mobile)
  for(const [item,label] of [[2,'清洁区域'],[3,'行动能力'],[4,'就诊医院'],[1,'配送餐次']] as const){
    await page.goto(mobile+'/booking?serviceItemId='+item)
    await expect(page.locator('.specialist')).toContainText(label)
    await expect(page.locator('.specialist input[type=text]').first()).toHaveValue('')
  }
})
