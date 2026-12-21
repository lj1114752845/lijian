import { createApp } from 'vue'
import {
  Button,
  Cell,
  Checkbox,
  CheckboxGroup,
  DatePicker,
  Field,
  Loading,
  Picker,
  Popup,
  Radio,
  RadioGroup,
  TimePicker,
  Toast,
  Dialog,
} from 'vant'
import 'vant/lib/index.css'

import App from './App.vue'
import './style.css'

const app = createApp(App)
;[
  Button,
  Cell,
  Checkbox,
  CheckboxGroup,
  DatePicker,
  Field,
  Loading,
  Picker,
  Popup,
  Radio,
  RadioGroup,
  TimePicker,
  Toast,
  Dialog,
].forEach((c) => app.use(c))

app.mount('#app')
