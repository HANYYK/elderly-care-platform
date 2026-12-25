import { defineConfig } from 'playwright/test'
if (process.env.YILIN_ISOLATED !== '1') throw Error('请从 run-tests.bat 启动隔离测试')
export default defineConfig({
  testDir: './tests', workers: 1, timeout: 90000,
  expect: {timeout: 10000},
  reporter: [['line'],['html',{outputFolder:'../../output/test-reports/html',open:'never'}],
    ['json',{outputFile:'../../output/test-reports/results.json'}],
    ['junit',{outputFile:'../../output/test-reports/junit.xml'}]],
  outputDir:'../../output/test-reports/artifacts',
  use:{actionTimeout:10000,locale:'zh-CN',timezoneId:'Asia/Shanghai',screenshot:'only-on-failure'},
  projects:[
    {name:'chromium',use:{browserName:'chromium'}},
    {name:'webkit',grep:/@mobile/,use:{browserName:'webkit'}},
  ],
})
